package local.dashboard;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The QR code is read back by a reader written for this test from the tables of the standard, not from the class that draws it. */
public final class BillCodeTest {
    private static int checks;
    private static void is(Object want,Object got) { checks++; if(!want.equals(got)) throw new AssertionError("Wanted "+want+", got "+got); }
    private static final String[] FORMATS={"101010000010010","101000100100101","101111001111100","101101101001011","100010111111001","100000011001110","100111110010111","100101010100000"};
    private static final int[][] MARKS={{},{},{6,18},{6,22},{6,26},{6,30},{6,34},{6,22,38},{6,24,42},{6,26,46},{6,28,50},{6,30,54},{6,32,58},{6,34,62},{6,26,46,66},{6,26,48,70},{6,26,50,74},{6,30,54,78},{6,30,56,82},{6,30,58,86},{6,34,62,90}};
    /** For level M: check bytes in a block, then blocks and their data bytes, twice. */
    private static final int[][] TABLE={{},{10,1,16,0,0},{16,1,28,0,0},{26,1,44,0,0},{18,2,32,0,0},{24,2,43,0,0},{16,4,27,0,0},{18,4,31,0,0},{22,2,38,2,39},{22,3,36,2,37},{26,4,43,1,44},{30,1,50,4,51},{22,6,36,2,37},{22,8,37,1,38},{24,4,40,5,41},{24,5,41,5,42},{28,7,45,3,46},{28,10,46,1,47},{26,9,43,4,44},{26,3,44,11,45},{26,3,41,13,42}};
    private static final int[] EXP=new int[512],LOG=new int[256];
    static { int x=1; for(int i=0;i<255;i++) { EXP[i]=EXP[i+255]=x; LOG[x]=i; x*=2; if(x>255) x^=285; } }

    private static String read(Qr code) {
        int n=code.size,version=(n-17)/4; boolean[][] own=new boolean[n][n];
        // Corners, their borders and the format beside them.
        for(int y=0;y<n;y++) for(int x=0;x<n;x++) own[y][x]=x<9 && y<9 || x>=n-8 && y<9 || x<9 && y>=n-8 || x==6 || y==6 || version>=7 && (x>=n-11 && y<6 || y>=n-11 && x<6);
        int[] marks=MARKS[version]; for(int a:marks) for(int b:marks) { if(a==6 && b==6 || a==6 && b==n-7 || a==n-7 && b==6) continue; for(int y=-2;y<=2;y++) for(int x=-2;x<=2;x++) { own[b+y][a+x]=true; is(Math.abs(x)==2 || Math.abs(y)==2 || x==0 && y==0,code.dark(a+x,b+y)); } }
        String corner="1111111100000110111011011101101110110000011111111"; for(int y=0;y<7;y++) for(int x=0;x<7;x++) { boolean on=corner.charAt(y*7+x)=='1'; is(on,code.dark(x,y)); is(on,code.dark(n-7+x,y)); is(on,code.dark(x,n-7+y)); }
        for(int i=0;i<8;i++) { is(false,code.dark(7,i)); is(false,code.dark(i,7)); is(false,code.dark(n-8,i)); is(false,code.dark(i,n-8)); is(false,code.dark(7,n-1-i)); is(false,code.dark(n-1-i,7)); }
        for(int i=8;i<n-8;i++) { is(i%2==0,code.dark(i,6)); is(i%2==0,code.dark(6,i)); } is(true,code.dark(8,n-8));
        StringBuilder one=new StringBuilder(),two=new StringBuilder(); for(int x:new int[]{0,1,2,3,4,5,7,8}) one.append(code.dark(x,8)?1:0); for(int y:new int[]{7,5,4,3,2,1,0}) one.append(code.dark(8,y)?1:0);
        for(int i=0;i<7;i++) two.append(code.dark(8,n-1-i)?1:0); for(int i=0;i<8;i++) two.append(code.dark(n-8+i,8)?1:0); is(one.toString(),two.toString()); int mask=Arrays.asList(FORMATS).indexOf(one.toString()); is(true,mask>=0);
        if(version==7) { StringBuilder said=new StringBuilder(),other=new StringBuilder(); for(int i=17;i>=0;i--) { said.append(code.dark(n-11+i%3,i/3)?1:0); other.append(code.dark(i/3,n-11+i%3)?1:0); } is("000111110010010100",said.toString()); is("000111110010010100",other.toString()); }
        List<Integer> bits=new ArrayList<>(); boolean up=true;
        for(int right=n-1;right>0;right-=2) { if(right==6) right--; for(int i=0;i<n;i++) { int y=up?n-1-i:i; for(int x=right;x>right-2;x--) if(!own[y][x]) { boolean flip; int r=y,c=x;
            switch(mask) { case 0: flip=(r+c)%2==0; break; case 1: flip=r%2==0; break; case 2: flip=c%3==0; break; case 3: flip=(r+c)%3==0; break; case 4: flip=(r/2+c/3)%2==0; break; case 5: flip=(r*c)%2+(r*c)%3==0; break; case 6: flip=((r*c)%2+(r*c)%3)%2==0; break; default: flip=((r+c)%2+(r*c)%3)%2==0; }
            bits.add(code.dark(x,y)!=flip?1:0); } } up=!up; }
        int[] shape=TABLE[version]; int count=shape[1]+shape[3],most=Math.max(shape[2],shape[4]),at=0; int[][] blocks=new int[count][]; for(int b=0;b<count;b++) blocks[b]=new int[(b<shape[1]?shape[2]:shape[4])+shape[0]];
        for(int i=0;i<most;i++) for(int[] block:blocks) if(i<block.length-shape[0]) { block[i]=eight(bits,at); at+=8; } for(int i=0;i<shape[0];i++) for(int[] block:blocks) { block[block.length-shape[0]+i]=eight(bits,at); at+=8; } is(true,bits.size()-at<8 && bits.size()>=at);
        List<Integer> data=new ArrayList<>(); for(int[] block:blocks) { for(int root=0;root<shape[0];root++) { int sum=0; for(int one1:block) sum=(sum==0?0:EXP[LOG[sum]+root])^one1; is(0,sum); } for(int i=0;i<block.length-shape[0];i++) for(int b=7;b>=0;b--) data.add(block[i]>>b&1); }
        is(4,bits(data,0,4)); int wide=version<10?8:16,size=bits(data,4,wide); byte[] out=new byte[size]; for(int i=0;i<size;i++) out[i]=(byte)bits(data,4+wide+8*i,8); return new String(out,StandardCharsets.UTF_8);
    }
    private static int eight(List<Integer> bits,int at) { return bits(bits,at,8); }
    private static int bits(List<Integer> bits,int at,int count) { int value=0; for(int i=0;i<count;i++) value=value*2+bits.get(at+i); return value; }

    public static void main(String[] none) throws Exception {
        // The worked example of "HELLO WORLD" at 1-M.
        int[] hello={32,91,11,120,209,114,220,77,67,64,236,17,236,17,236,17},want={196,35,39,119,235,215,231,226,93,23}; byte[] data=new byte[16]; for(int i=0;i<16;i++) data[i]=(byte)hello[i]; byte[] checks10=Qr.checks(data,10); for(int i=0;i<10;i++) is(want[i],checks10[i]&255);
        // What each version holds, by the standard, filled to the last byte; one more takes the next version.
        int[] holds={14,26,42,62,84,106,122,152,180,213,251,287,331,362,412,450,504,560,624,666}; java.util.Random any=new java.util.Random(7);
        for(int v=1;v<=20;v++) for(int less=0;less<3;less++) { StringBuilder text=new StringBuilder(); while(text.length()<holds[v-1]-less) text.append((char)(32+any.nextInt(95))); Qr code=Qr.of(text.toString()); is(17+4*v,code.size); is(text.toString(),read(code)); }
        try { Qr.of(new String(new char[667]).replace('\0','a')); throw new AssertionError("Too long was taken"); } catch(IllegalArgumentException right) { checks++; }

        KeyPairGenerator maker=KeyPairGenerator.getInstance("EC"); maker.initialize(256); int longest=0;
        // Many keys, so that odd and even points and short numbers all come up.
        for(int i=0;i<300;i++) {
            KeyPair pair=maker.generateKeyPair(); Seal seal=Seal.make(pair.getPrivate(),pair.getPublic(),"p/r","i",new String[]{"","1","2","",""},15.268911,-76.387122,8,1798089120000L);
            BillCode made=BillCode.make(pair.getPrivate(),pair.getPublic(),"COBIT","First and Final Bill 12345678, Under processing","Date: 2026-12-26","Amount: INR 1234567890.00",BillCode.gps(seal),BillCode.saved(1798089120000L)),back=BillCode.read(made.text);
            is(made.text,back.text); is(made.phone,back.phone); longest=Math.max(longest,made.text.length()); if(i<20) is(made.text,read(Qr.of(made.text)));
            if(i<20) { String[][] changes={{"INR 1234567890.00","INR 1234567891.00"},{"15.268911","15.268912"},{"2026-12-26\n","2026-12-27\n"},{"Final Bill 12345678","Final Bill 12345679"},{"Saved: 2","Saved: 3"},{"within 8 m","within 9 m"}}; for(String[] one:changes) { String other=made.text.replace(one[0],one[1]); is(false,other.equals(made.text)); is(true,BillCode.like(other)); is(true,BillCode.read(other)==null); } }
        }
        KeyPair mine=maker.generateKeyPair(),theirs=maker.generateKeyPair(); BillCode a=BillCode.make(mine.getPrivate(),mine.getPublic(),"ARTO","RA 1","Amount: INR 5.00",BillCode.gps(null),BillCode.saved(0)),b=BillCode.make(theirs.getPrivate(),theirs.getPublic(),"ARTO","RA 1","Amount: INR 5.00",BillCode.gps(null),BillCode.saved(0));
        is("none",a.get("GPS")); is("not recorded",a.get("Saved")); is("ARTO RA 1",a.title()); is("",a.get("Work")); is(false,a.phone.equals(b.phone));
        // Another phone's signature or fingerprint under these words.
        String code=a.text.substring(a.text.indexOf("Code: ")),other=b.text.substring(b.text.indexOf("Code: ")); is(true,BillCode.read(a.text.replace(code,other))==null); is(true,BillCode.read(a.text.replace(a.phone,b.phone))==null); is(true,BillCode.read(a.text.replace(a.phone,b.phone).replace(code,other))!=null);
        // As it comes from a scanner or a chat.
        is(a.text,BillCode.read("Scanned:\r\n"+a.text.replace("\n","\r\n")+"\r\n thank you").text); is(false,BillCode.like("hello")); is(false,BillCode.like(null)); is(true,BillCode.read(a.text.substring(0,a.text.length()-1))==null);
        // A line cannot be slipped in through a name.
        BillCode sly=BillCode.make(mine.getPrivate(),mine.getPublic(),"COBIT","RA 1\nAmount: INR 9.00","Amount: INR 5.00",""); is("INR 5.00",sly.get("Amount")); is(true,BillCode.read(sly.text)!=null);
        // As scanners and chats pass it on: lines run together, or the end broken up.
        String wide=BillCode.make(mine.getPrivate(),mine.getPublic(),"COBIT","RA Bill 3, Draft","Date: 2026-12-26","Amount: INR 5.00",BillCode.gps(null),"Measured: ARTO SM-M115F "+b.phone+", edited since",BillCode.saved(1798089120000L)).text;
        is(wide,BillCode.read(wide.replace("\n"," ")).text); is(wide,BillCode.read(wide.replace("\n","\n\n ")).text); is(wide,BillCode.read(wide.substring(0,wide.length()-60)+"\n"+wide.substring(wide.length()-60)).text); is(true,BillCode.read(wide.replace("INR 5.00","INR 6.00").replace("\n"," "))==null); is(true,BillCode.read(wide.replace(b.phone,a.phone))==null);
        // The phones: ARTO's first, then those of the measurements, each once.
        Seal there=Seal.make(theirs.getPrivate(),theirs.getPublic(),"p/r","i",new String[]{"","1","","",""},15.1,76.2,8,1); is(b.phone,there.phone()); Mark sealed=new Mark(),typed=new Mark(),old=new Mark(); sealed.seal=there; typed.by="COBIT M1 "+a.phone; is(a.phone,typed.phone()); is("",old.phone());
        is("COBIT M1 "+a.phone+", phone "+b.phone,BillCode.measured("","COBIT",a.phone,"M1",Arrays.asList(typed,sealed,typed))); is("not recorded",BillCode.measured("","COBIT",a.phone,"M1",Arrays.asList(old))); is("COBIT M1 "+a.phone+", some unknown",BillCode.measured("","COBIT",a.phone,"M1",Arrays.asList(old,typed)));
        String arto=BillCode.device("ARTO","SM-M115F",b.phone); is(arto,BillCode.measured(arto,"COBIT",a.phone,"M1",Arrays.asList(old,sealed))); is(arto+", edited since, COBIT M1 "+a.phone,BillCode.measured(arto+", edited since","COBIT",a.phone,"M1",Arrays.asList(old,typed)));
        // Changed figures are of the phone they were changed on; a changed description is not.
        Mark.here=()->arto; Mark edited=typed.copy(); edited.edit(new String[]{"a","1","","",""},new String[]{"b","1","","",""},false,null); is(typed.by,edited.by); edited.edit(new String[]{"a","1","","",""},new String[]{"a","2","","",""},false,null); is(arto,edited.by); is(arto,Mark.fresh(null).by); is(arto,edited.plain().by); Mark.here=()->"";
        is("2026-12-24 10:42:00",BillCode.time(1798089120000L)); is(true,BillCode.later(null,null)==null);
        System.out.println("BillCodeTest passed: "+checks+" checks, longest text "+longest+", version "+(Qr.of(new String(new char[longest]).replace('\0','a')).size-17)/4);
    }
}
