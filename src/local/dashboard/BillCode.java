package local.dashboard;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the QR code of a bill says: which bill, what it comes to, where it was measured, when it was last saved and on which
 * phone, in words anyone can read, signed with the key that seals measurements and never leaves the phone. A changed word no
 * longer fits. The same class is in both apps, so change it in both.
 */
final class BillCode {
    private static final Pattern WHOLE=Pattern.compile("(?:COBIT|ARTO) [^\\n]{1,120}\\n(?:[A-Z][A-Za-z]{2,14}: [^\\n]{1,120}\\n){1,8}Phone: ([0-9A-F]{4}(?: [0-9A-F]{4}){3})\\nCode: ([A-Za-z0-9_-]{130})(?![A-Za-z0-9_-])");
    /** How Java writes a P-256 key, up to its point. */
    private static final byte[] HEAD=new BigInteger("3059301306072A8648CE3D020106082A8648CE3D03010703420004",16).toByteArray();
    private static final BigInteger P=new BigInteger("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFF",16), B=new BigInteger("5AC635D8AA3A93E7B3EBBD55769886BC651D06B0CC53B0F63BCE3C3E27D2604B",16);

    /** All of it, as in the QR code, and the same without the signature. */ final String text,words;
    /** The fingerprint of the phone it was made on. */ final String phone;
    private BillCode(String text,String words,String phone) { this.text=text; this.words=words; this.phone=phone; }

    /** @param app COBIT or ARTO  @param lines each "Name: value"; those that are empty are left out */
    static BillCode make(PrivateKey secret,PublicKey known,String app,String title,String... lines) throws GeneralSecurityException {
        byte[] point=point(known.getEncoded()); StringBuilder all=new StringBuilder(app+" "+line(title)); for(String one:lines) if(!one.isEmpty()) all.append('\n').append(line(one));
        String phone=phone(point),words=all+"\nPhone: "+phone; Signature signature=Signature.getInstance("SHA256withECDSA"); signature.initSign(secret); signature.update(words.getBytes(StandardCharsets.UTF_8));
        byte[] both=new byte[97]; both[0]=(byte)(2+(point[64]&1)); System.arraycopy(point,1,both,1,32); byte[] der=signature.sign(); int first=der[3]; number(der,4,first,both,33); number(der,6+first,der[5+first],both,65);
        return new BillCode(words+"\nCode: "+Base64.getUrlEncoder().withoutPadding().encodeToString(both),words,phone);
    }
    private static String line(String text) { text=text.replaceAll("[\\p{Cntrl}\\s]+"," ").trim(); return text.length()>120?text.substring(0,120).trim():text; }

    /** The code found in this text, or null if there is none or a word of it was changed. */
    static BillCode read(String scanned) { for(Matcher one:find(scanned)) { BillCode code=read(one); if(code!=null) return code; } return null; }
    private static BillCode read(Matcher found) {
        try {
            byte[] both=Base64.getUrlDecoder().decode(found.group(2)),point=open(both); if(point==null || !phone(point).equals(found.group(1))) return null; String text=found.group(),words=text.substring(0,text.lastIndexOf('\n'));
            ByteArrayOutputStream key=new ByteArrayOutputStream(); key.write(HEAD,0,HEAD.length); key.write(point,1,64); Signature signature=Signature.getInstance("SHA256withECDSA"); signature.initVerify(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(key.toByteArray())));
            signature.update(words.getBytes(StandardCharsets.UTF_8)); return signature.verify(der(both))?new BillCode(text,words,found.group(1)):null;
        } catch(GeneralSecurityException | IllegalArgumentException wrong) { return null; }
    }
    /** Whether there is a code in this text at all, true or false. */
    static boolean like(String scanned) { return !find(scanned).isEmpty(); }
    /** As it was signed; and as some scanners and chats pass it on, with its lines run together or its end broken up. */
    private static List<Matcher> find(String scanned) {
        List<Matcher> all=new ArrayList<>(); if(scanned==null || scanned.length()>20000) return all; String text=scanned.replace("\r\n","\n").replace('\r','\n'),flat=text.replaceAll("[\\s\\u00A0\\u200B\\uFEFF]+"," ").replaceAll(" (Date|Amount|GPS|Saved|Measured|Rows|Taken|Sheet|Phone|Code): ","\n$1: ");
        int end=flat.lastIndexOf("\nCode: ")+7; String tail=end<7?"":flat.substring(end).replace(" ",""); for(String one:new String[]{text,flat,end<7?"":flat.substring(0,end)+tail.substring(0,Math.min(130,tail.length()))}) { Matcher found=WHOLE.matcher(one); if(found.find()) all.add(found); } return all;
    }
    /** What stands behind this name; empty if nothing does. */
    String get(String name) { for(String one:words.split("\n")) if(one.startsWith(name+": ")) return one.substring(name.length()+2); return ""; }
    String title() { return words.substring(0,words.indexOf('\n')); }

    // The parts of it

    static String gps(Seal seal) { return "GPS: "+(seal==null?"none":seal.place+" within "+seal.near+" m, "+time(seal.at).substring(0,16)); }
    static String saved(long at) { return "Saved: "+(at==0?"not recorded":time(at)); }
    static String time(long at) { return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss",Locale.ENGLISH).format(Instant.ofEpochMilli(at).atZone(ZoneId.of("Asia/Kolkata"))); }
    /**
     * The phones the measurements were taken on, by app, model and fingerprint.
     * @param first the one that vouches for all of them, or empty  @param app the app asking, on the phone `mine`
     */
    static String measured(String first,String app,String mine,String model,Iterable<Mark> marks) {
        List<String> all=new ArrayList<>(); if(!first.isEmpty()) all.add(first); Set<String> seen=new HashSet<>(); boolean unknown=false;
        for(Mark one:marks) { String phone=one.phone(); if(phone.isEmpty()) unknown=true; else if(!first.contains(phone) && seen.add(phone)) all.add(one.by.endsWith(phone)?one.by:phone.equals(mine)?device(app,model,phone):"phone "+phone); }
        return all.isEmpty()?"not recorded":String.join(", ",all.subList(0,Math.min(2,all.size())))+(all.size()>2?" and "+(all.size()-2)+" more":"")+(unknown && first.isEmpty()?", some unknown":"");
    }
    static String device(String app,String model,String phone) { return app+" "+(model.isEmpty()?"":model+" ")+phone; }
    /** The fingerprint of a key as a seal keeps it; empty if it is none. */
    static String phone(String key) { try { return phone(point(Base64.getDecoder().decode(key))); } catch(GeneralSecurityException | IllegalArgumentException wrong) { return ""; } }
    /** The later of two, either of which may be null. */
    static Seal later(Seal one,Seal other) { return one==null || other!=null && other.at>one.at?other:one; }

    // Keys and signatures, as short as they can be written

    private static byte[] point(byte[] all) throws GeneralSecurityException { if(all.length!=HEAD.length+64 || !Arrays.equals(HEAD,Arrays.copyOf(all,HEAD.length))) throw new GeneralSecurityException("Not a P-256 key"); return Arrays.copyOfRange(all,HEAD.length-1,all.length); }
    /** The first eight bytes of the key's SHA-256. */
    private static String phone(byte[] point) throws GeneralSecurityException { byte[] hash=MessageDigest.getInstance("SHA-256").digest(point); StringBuilder text=new StringBuilder(); for(int i=0;i<8;i++) text.append(i>0 && i%2==0?" ":"").append(String.format(Locale.ROOT,"%02X",hash[i])); return text.toString(); }
    /** The whole point of a shortened one; null if it is not on the curve. */
    private static byte[] open(byte[] both) {
        BigInteger x=new BigInteger(1,Arrays.copyOfRange(both,1,33)); if(both[0]!=2 && both[0]!=3 || x.compareTo(P)>=0) return null;
        BigInteger square=x.pow(3).subtract(x.multiply(BigInteger.valueOf(3))).add(B).mod(P),y=square.modPow(P.add(BigInteger.ONE).shiftRight(2),P); if(!y.multiply(y).mod(P).equals(square)) return null; if(y.testBit(0)!=(both[0]==3)) y=P.subtract(y);
        byte[] point=new byte[65]; point[0]=4; System.arraycopy(both,1,point,1,32); byte[] end=y.toByteArray(); number(end,0,end.length,point,33); return point;
    }
    /** A number at the right end of its 32 bytes. */
    private static void number(byte[] from,int at,int size,byte[] into,int place) { while(size>32) { at++; size--; } System.arraycopy(from,at,into,place+32-size,size); }
    private static byte[] der(byte[] both) {
        byte[] r=new BigInteger(1,Arrays.copyOfRange(both,33,65)).toByteArray(),s=new BigInteger(1,Arrays.copyOfRange(both,65,97)).toByteArray(); ByteArrayOutputStream all=new ByteArrayOutputStream();
        all.write(0x30); all.write(4+r.length+s.length); all.write(2); all.write(r.length); all.write(r,0,r.length); all.write(2); all.write(s.length); all.write(s,0,s.length); return all.toByteArray();
    }
}
