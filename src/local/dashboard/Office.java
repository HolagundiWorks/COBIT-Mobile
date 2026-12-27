package local.dashboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Keeps this phone and COBIT on the PC alike. The PC asks, at the address that also serves its browser, so nothing has to be open on the PC.
 * Projects and clients go both ways. Frozen agreements come down as finalised agreements, and what was measured goes up as a running bill,
 * without rates. The PC decides over shared projects, agreements, rates and the bills it has taken; the phone over its measurements until then.
 */
final class Office {
    /** Contracts from the PC. ARTO on the phone clears away lists marked "esti-" that are not its own, so this is another mark. */
    static final String MARK="office-";
    static final String TAKEN="The office has taken this bill. Make a new one for further work, or ask the office to return it.";
    static final String THERE="This project is in COBIT on the PC too, and its details are changed there.";
    private static final String BILL="bill-",/** The project here for one of the PC. */ HOME="project-",/** A client or an agreement that was exchanged: gone here, it was deleted here. */ CLIENT="client-",AGREED="agreed-";
    private Office() { }

    /** Not among the documents of a backup: it holds the key. */
    static SharedPreferences store(Context context) { return Vault.open(context,"office"); }
    static boolean on(Context context) { return !store(context).getString("key","").isEmpty(); }
    static String pc(Context context) { return store(context).getString("pcName",""); }
    static String about(Context context) {
        SharedPreferences data=store(context); if(!on(context)) return "Projects, agreements and bills, with your PC"; long at=data.getLong("synced",0);
        return at==0?"Connected":"Synced "+java.time.format.DateTimeFormatter.ofPattern("d MMM, h:mm a",Locale.ENGLISH).format(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.of("Asia/Kolkata")));
    }

    /** A PC that gave the code of this phone. It gets a key, which both prove from then on. What was exchanged with another company does not hold for it. */
    static synchronized JSONObject pair(Context context,String pc,String name) throws JSONException {
        if(!pc.matches("[0-9a-f]{32}")) throw new IllegalArgumentException("Bad request");
        SharedPreferences data=store(context); SharedPreferences.Editor edit=data.edit(); String had=data.getString("pc","");
        // Until sync by this address there was a sign-in to the same company, whose bills are kept.
        if(!had.equals(pc)) { for(String key:data.getAll().keySet()) if(key.startsWith(HOME) || key.startsWith(CLIENT) || key.startsWith(AGREED) || key.startsWith(BILL) && !had.isEmpty()) edit.remove(key); edit.remove("since").remove("projects").remove("synced"); }
        for(String old:new String[]{"host","port","user","password","fingerprint","known","wrong"}) edit.remove(old);
        String key=hex(Crypt.random(32)),me=data.getString("me",""); if(me.isEmpty()) me=CobitStore.id(); String called=name.replaceAll("[^A-Za-z0-9 _.-]","").trim();
        if(!edit.putString("pc",pc).putString("pcName",called.isEmpty()?"PC":called.length()>40?called.substring(0,40):called).putString("key",key).putString("me",me).commit()) throw new IllegalStateException("The phone could not store this");
        return new JSONObject().put("Id",me).put("Name",App.NAME+" on "+android.os.Build.MODEL).put("Key",key);
    }
    /** Projects, agreements and bills stay. */
    static synchronized void leave(Context context) { store(context).edit().remove("key").remove("synced").commit(); }
    static boolean known(Context context,String key) { String mine=store(context).getString("key",""); return !mine.isEmpty() && java.security.MessageDigest.isEqual(mine.getBytes(StandardCharsets.UTF_8),key.getBytes(StandardCharsets.UTF_8)); }
    /** Proves the key to the PC it was given to, for this very certificate. To any other it says nothing. */
    static synchronized JSONObject hello(Context context,String pc,String nonce,String fingerprint) throws JSONException {
        SharedPreferences data=store(context); String key=data.getString("key",""); if(key.isEmpty() || !data.getString("pc","").equals(pc) || nonce.length()!=64) return new JSONObject().put("Name","").put("Proof","").put("Waiting",false);
        try { return new JSONObject().put("Name",App.NAME+" on "+android.os.Build.MODEL).put("Proof",proof(key,nonce,fingerprint)).put("Waiting",waiting(context)); }
        catch(java.security.GeneralSecurityException impossible) { throw new IllegalStateException(impossible); }
    }
    static String proof(String key,String nonce,String fingerprint) throws java.security.GeneralSecurityException {
        byte[] secret=new byte[key.length()/2]; for(int i=0;i<secret.length;i++) secret[i]=(byte)Integer.parseInt(key.substring(2*i,2*i+2),16);
        javax.crypto.Mac mac=javax.crypto.Mac.getInstance("HmacSHA256"); mac.init(new javax.crypto.spec.SecretKeySpec(secret,"HmacSHA256")); return hex(mac.doFinal(("cobit-sync\n"+nonce+"\n"+fingerprint).getBytes(StandardCharsets.UTF_8))).toUpperCase(Locale.ROOT);
    }
    private static String hex(byte[] bytes) { StringBuilder all=new StringBuilder(); for(byte one:bytes) all.append(String.format(Locale.ROOT,"%02x",one)); return all.toString(); }

    // What the PC has

    /** One contractor's agreement in a project there. */
    static final class Agreement {
        final JSONObject project,there; final String contractor,version,/** Of the contract here, whatever its version. */ family,/** Of the contract here made from this version. */ id;
        private Agreement(JSONObject project,JSONObject there) { this.project=project; this.there=there; contractor=text(there,"Contractor"); version=text(there,"Version"); String office=text(project,"Id"),whose=contractor.toLowerCase(Locale.ROOT); family=MARK+EstiBill.key(office,whose); id=MARK+EstiBill.key(office,whose,version); }
        String name() { String number=text(project,"Number"); return (number.isEmpty()?"":number+" · ")+text(project,"Name"); }
        int items() { JSONArray works=there.optJSONArray("Works"); return works==null?0:works.length(); }
        /** Those that the phone can measure, by the key they have here. */
        Map<String,JSONObject> works() { Map<String,JSONObject> all=new LinkedHashMap<>(); for(JSONObject one:list(there.optJSONArray("Works"))) if(EstiBill.unit(text(one,"Unit"))!=null) all.put(EstiBill.key(text(one,"SourceId")),one); return all; }
        /** Its bills in the PC's books, as they are read out. */
        List<String> bills() {
            List<String> all=new ArrayList<>(); for(JSONObject one:list(project.optJSONArray("Bills"))) if(text(one,"Contractor").equalsIgnoreCase(contractor)) { BigDecimal amount=number(one,"Amount"); all.add("RA bill "+one.optInt("Number")+(one.optBoolean("Final")?", certified"+(amount==null?"":", ₹ "+Cobit.money(amount)):", being checked")); } return all;
        }
    }
    static List<Agreement> agreements(Context context) {
        List<Agreement> all=new ArrayList<>(); JSONArray projects; try { projects=new JSONArray(store(context).getString("projects","[]")); } catch(JSONException damaged) { return all; }
        for(JSONObject project:list(projects)) for(JSONObject one:list(project.optJSONArray("Agreements"))) all.add(new Agreement(project,one)); return all;
    }
    /** The next bill of an agreement of the PC, with its rates and a number not used there. */
    static Cobit.Book bill(Context context,String family) { Agreement there=agreement(context,family); return CobitStore.of(context).officeBill(family,there==null?1:there.there.optInt("NextBill",1)); }
    /** The one now in force; null if the PC does not share it any more. */
    static Agreement agreement(Context context,String family) { for(Agreement one:agreements(context)) if(one.family.equals(family)) return one; return null; }
    private static List<JSONObject> list(JSONArray from) { List<JSONObject> all=new ArrayList<>(); if(from!=null) for(int i=0;i<from.length();i++) { JSONObject one=from.optJSONObject(i); if(one!=null) all.add(one); } return all; }
    private static String text(JSONObject from,String field) { return from.isNull(field)?"":from.optString(field); }
    private static BigDecimal number(JSONObject from,String field) { try { return from.isNull(field)?null:new BigDecimal(from.optString(field)); } catch(NumberFormatException damaged) { return null; } }

    /** The project here for one of the PC; null if there is none, or it was deleted here. */
    private static Project home(Context context,String pc) { return CobitStore.of(context).project(store(context).getString(HOME+pc,"")); }
    /** Whether the PC has this project, which is then changed there. */
    static boolean linked(SharedPreferences data,String project) {
        if(data.getString("key","").isEmpty()) return false; for(Map.Entry<String,?> one:data.getAll().entrySet()) if(one.getKey().startsWith(HOME) && project.equals(one.getValue())) return data.getString("projects","").contains('"'+one.getKey().substring(HOME.length())+'"'); return false;
    }
    /** What the PC says about a project, by the names it has here. What it leaves empty stays. */
    private static Map<String,String> fields(JSONObject project) {
        Map<String,String> fields=new LinkedHashMap<>(); String[][] all={{"name","Name"},{"number","Number"},{"client","Client"},{"location","Location"},{"site","SiteAddress"}};
        for(String[] one:all) { String value=text(project,one[1]).trim(); if(!value.isEmpty()) fields.put(one[0],value.length()>300?value.substring(0,300):value); } return fields;
    }
    /** Puts the agreement among those here, or its next version there. False if it is there already. */
    static synchronized boolean take(Context context,Agreement from) {
        String office=text(from.project,"Id"); CobitStore store=CobitStore.of(context); Project home=home(context,office);
        if(home==null) { home=store.officeProject("",fields(from.project),text(from.project,"Code")); store(context).edit().putString(HOME+office,home.id).commit(); }
        store(context).edit().putBoolean(AGREED+from.family,true).commit();
        List<Contract.Line> lines=new ArrayList<>();
        for(Map.Entry<String,JSONObject> one:from.works().entrySet()) {
            JSONObject work=one.getValue(); String called=(text(work,"Code")+" "+text(work,"Specification")).replaceAll("\\s+"," ").trim(); Cobit.Item item=new Cobit.Item(one.getKey()); item.name=called.length()>300?called.substring(0,299)+"…":called; item.unit=EstiBill.unit(text(work,"Unit")); item.shape.form=EstiBill.form(text(work,"Template"));
            BigDecimal rate=number(work,"Rate"),agreed=number(work,"AgreedQuantity"); item.rate=rate==null || rate.signum()<0?null:rate.setScale(2,RoundingMode.HALF_UP); if(agreed!=null && (agreed.signum()<=0 || agreed.compareTo(new BigDecimal("999999999"))>0)) agreed=null; lines.add(new Contract.Line(item,agreed==null?null:agreed.setScale(2,RoundingMode.HALF_UP)));
        }
        Map<String,String> fields=new LinkedHashMap<>(); fields.put("client",text(from.project,"Client")); fields.put("work",text(from.project,"Name")); fields.put("site",text(from.project,"SiteAddress").isEmpty()?text(from.project,"Location"):text(from.project,"SiteAddress")); fields.put("number",text(from.project,"Number"));
        return store.agree(from.family,from.id,"COBIT on the PC, "+from.version,home,fields,lines);
    }

    // Bills

    /** Its message is written for the user. */
    private static final class No extends Exception { No(String message) { super(message); } }

    /** The measurements of a bill as the PC reads them. */
    private static JSONArray items(Cobit.Book book,Agreement now,/** The contract of that version. */ Contract contract) throws No, JSONException {
        JSONArray items=new JSONArray(); Map<String,JSONObject> works=now.works();
        for(Cobit.Entry entry:book.entries) {
            JSONArray rows=new JSONArray(); JSONObject work=works.get(entry.item.key); if(entry.rows.isEmpty()) continue;
            Contract.Line line=contract==null?null:contract.line(entry.item.key); if(work==null || line==null) throw new No("This is not in the agreement now: "+entry.item.name);
            BigDecimal agreed=line.item.rate,here=entry.item.rate; if(!line.item.unit.equals(entry.item.unit) || (agreed==null?here!=null:here==null || agreed.compareTo(here)!=0)) throw new No("The agreement has changed since. Choose Take current rates in this bill, then send it.");
            if(Cobit.sum(entry).wrong>0) throw new No("Correct the measurements marked check first");
            for(Cobit.Row one:entry.rows) {
                if(one.mark.gone()) continue; JSONArray fields=work.optJSONArray("Fields"); String[] made;
                try { made=EstiBill.row(text(work,"Template"),fields==null?0:fields.length(),one.cells); } catch(IllegalArgumentException | ArithmeticException no) { throw new No("The office cannot measure this item by these sizes: "+entry.item.name); }
                if(made==null) continue; String notes=Measurement.notes(one.cells[0]); if(one.mark.seal!=null) notes=(notes+" On site, "+one.mark.seal.about()).trim();
                rows.put(new JSONObject().put("Id",one.id).put("Description",Measurement.plain(one.cells[0])).put("Deduct",!made[0].isEmpty()).put("Count",made[1]).put("A",made[2]).put("B",made[3]).put("C",made[4]).put("Formula","").put("Notes",notes));
            }
            if(rows.length()>0) items.put(new JSONObject().put("SourceId",text(work,"SourceId")).put("Template",text(work,"Template")).put("Rows",rows));
        }
        if(items.length()==0) throw new No("Nothing is measured yet"); return items;
    }
    /** Of what was measured, to see whether that has changed since. */
    private static String mark(Cobit.Book book) { StringBuilder all=new StringBuilder(book.date); for(Cobit.Entry entry:book.entries) for(Cobit.Row one:entry.rows) if(!one.mark.gone()) all.append("\n").append(entry.item.key).append("\n").append(one.id).append("\n").append(String.join("\n",one.cells)); return EstiBill.key(all.toString()); }

    /** Hands the bill to the next sync. Says what is wrong, or nothing. */
    static synchronized String send(Context context,String id) {
        CobitStore store=CobitStore.of(context); Cobit.Book book=store.book(id); if(book==null || book.office.isEmpty()) return "This bill does not belong to an agreement from the office"; if(!on(context)) return "Connect COBIT on the PC first. More, COBIT on the PC, tells how.";
        SharedPreferences data=store(context); JSONObject had=bill(data,id); if(had!=null && had.optBoolean("locked")) return TAKEN; Agreement now=agreement(context,book.office); if(now==null) return "The office does not share this agreement now";
        try {
            JSONArray items=items(book,now,store.contract(now.id)); int count=0; for(JSONObject one:list(items)) count+=one.getJSONArray("Rows").length(); String today=LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString(); long at=Math.max(System.currentTimeMillis(),had==null?0:had.optLong("at")+1);
            JSONArray details=new JSONArray(); String[][] all={{"Contractor",now.contractor},{"Bill on the phone",Cobit.label(book)},{"Measurements",count+" in "+items.length()+(items.length()==1?" item":" items")},{"Amount on the phone","₹ "+Cobit.money(Cobit.total(book).gross)}}; for(String[] one:all) details.put(new JSONObject().put("Name",one[0]).put("Value",one[1]));
            // The PC passes over "Sent"; here it tells which of our versions stands there.
            JSONObject source=new JSONObject().put("Contractor",now.contractor).put("AgreementVersion",now.version).put("BillDate",book.date).put("Items",items).put("Sent",at);
            String payload=new JSONObject().put("Title",Cobit.label(book)+(book.work.isEmpty()?"":", "+book.work)).put("Status","Sent").put("Date",today).put("Steps",new JSONArray()).put("Details",details).put("Reply","").put("Source",source).toString();
            keep(data,id,(had==null?new JSONObject():had).put("project",text(now.project,"Id")).put("payload",payload).put("at",at).put("mark",mark(book)).put("dirty",true).put("status","Waiting to be sent").put("reply","")); return "";
        } catch(No no) { return no.getMessage(); } catch(JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    private static JSONObject bill(SharedPreferences data,String id) { String text=data.getString(BILL+id,""); if(text.isEmpty()) return null; try { return new JSONObject(text); } catch(JSONException damaged) { Log.w(App.NAME,"Could not read what was sent",damaged); return null; } }
    private static void keep(SharedPreferences data,String id,JSONObject bill) { if(!data.edit().putString(BILL+id,bill.toString()).commit()) throw new IllegalStateException("The phone could not store this"); }

    /** In the office's books, so that nothing in it changes here. */
    static boolean taken(SharedPreferences data,String id) { JSONObject one=bill(data,id); return one!=null && one.optBoolean("locked"); }
    /** How the office has it: empty if it was never sent. */
    static String state(Context context,Cobit.Book book) {
        JSONObject one=bill(store(context),book.id); if(one==null) return ""; String status=one.optString("status"),reply=one.optString("reply").trim(),said=(status.equals("Sent")?"Sent to the office":status)+(reply.isEmpty()?"":": "+reply);
        if(one.optBoolean("locked")) return one.optBoolean("late") || !mark(book).equals(one.optString("mark"))?said+". Your last changes came too late for it: put them in a new bill":said;
        return mark(book).equals(one.optString("mark"))?said:said+". Changed here since: send it again";
    }

    // Both ways

    /** Whether the PC should sync now rather than at its next usual time. */
    private static boolean waiting(Context context) throws JSONException {
        for(Client one:CobitStore.of(context).clients()) if(!one.get("name").isEmpty() && !store(context).contains(client(one.get("name")))) return true;
        return gather(context,false).length()>0 || !unlinked(context).isEmpty();
    }
    private static String client(String name) { return CLIENT+EstiBill.key(name.trim().toLowerCase(Locale.ROOT)); }
    private static List<Project> unlinked(Context context) {
        java.util.Set<Object> linked=new java.util.HashSet<>(); for(Map.Entry<String,?> one:store(context).getAll().entrySet()) if(one.getKey().startsWith(HOME)) linked.add(one.getValue());
        List<Project> all=new ArrayList<>(); for(Project one:CobitStore.of(context).projects()) if(!one.get("name").isEmpty() && !linked.contains(one.id)) all.add(one); return all;
    }
    /** The first of three steps: what is new here, and up to where the PC's records are known. */
    static synchronized JSONObject begin(Context context) throws JSONException {
        SharedPreferences data=store(context); JSONArray projects=new JSONArray(),clients=new JSONArray(),linked=new JSONArray();
        for(String key:data.getAll().keySet()) if(key.startsWith(HOME)) linked.put(key.substring(HOME.length()));
        for(Project one:unlinked(context)) projects.put(new JSONObject().put("Id",one.id).put("Code",one.code).put("Name",one.get("name")).put("Number",one.get("number")).put("Client",one.get("client")).put("Location",one.get("location")).put("Site",one.get("site")));
        for(Client one:CobitStore.of(context).clients()) if(!one.get("name").isEmpty()) clients.put(new JSONObject().put("Name",one.get("name")).put("Contact",one.get("person")).put("Registration",one.get("registration")).put("Phone",one.get("phone")).put("Email",one.get("email")).put("Address",one.get("address")).put("New",!data.contains(client(one.get("name")))));
        return new JSONObject().put("Since",data.getLong("since",0)).put("Linked",linked).put("Projects",projects).put("Clients",clients);
    }
    /** The second: what the PC has. Its answers are taken in before anything is sent, so that none is written over. Returns the bills to send. */
    static synchronized JSONObject take(Context context,JSONObject from) throws JSONException {
        SharedPreferences data=store(context); CobitStore store=CobitStore.of(context); JSONObject got=from.getJSONObject("Exchange"),links=from.getJSONObject("Links"); JSONArray projects=from.getJSONArray("Projects");
        // The PC's records were put back to an older copy: what it lost goes there again.
        if(got.getLong("Since")<data.getLong("since",0)) again(data);
        answers(context,got); clients(context,from.getJSONArray("Clients")); projects(context,projects,links);
        if(!data.edit().putString("projects",projects.toString()).commit()) throw new IllegalStateException("The phone could not store this");
        String company=from.optString("Company").trim();
        for(Agreement one:agreements(context)) {
            boolean here=!store.versions(one.family).isEmpty(),mine=!company.isEmpty() && one.contractor.trim().equalsIgnoreCase(company);
            // The contractor's own comes by itself, once; another's when it is asked for.
            if(here || mine && !data.contains(AGREED+one.family) && home(context,text(one.project,"Id"))!=null) take(context,one);
        }
        JSONArray send=gather(context,true); if(send.length()==0) synced(context); return new JSONObject().put("Since",got.getLong("Since")).put("Records",send);
    }
    /** The third, if there were bills: how the PC has them now. */
    static synchronized JSONObject answer(Context context,JSONObject got) throws JSONException { answers(context,got); synced(context); return new JSONObject().put("done",true); }
    private static void synced(Context context) { store(context).edit().putLong("synced",System.currentTimeMillis()).commit(); CobitStore.of(context).tell(); }

    private static void clients(Context context,JSONArray there) {
        SharedPreferences data=store(context); CobitStore store=CobitStore.of(context); String[][] names={{"person","Contact"},{"registration","Registration"},{"phone","Phone"},{"email","Email"},{"address","Address"}};
        for(JSONObject one:list(there)) {
            String name=text(one,"Name").trim(); if(name.isEmpty() || name.length()>300) continue; String id=store.clientId(name); if(id.isEmpty() && data.contains(client(name))) continue; Client here=id.isEmpty()?null:store.client(id);
            Map<String,String> typed=new LinkedHashMap<>(); if(here==null) typed.put("name",name); for(String[] field:names) { String value=text(one,field[1]).trim(); if(!value.isEmpty() && value.length()<=300 && (here==null || here.get(field[0]).isEmpty())) typed.put(field[0],value); }
            if(!typed.isEmpty()) store.saveClient(id,typed);
        }
        SharedPreferences.Editor edit=data.edit(); for(Client one:store.clients()) if(!one.get("name").isEmpty()) edit.putBoolean(client(one.get("name")),true); edit.commit();
    }
    private static void projects(Context context,JSONArray there,JSONObject links) throws JSONException {
        SharedPreferences data=store(context); CobitStore store=CobitStore.of(context);
        for(java.util.Iterator<String> all=links.keys();all.hasNext();) { String here=all.next(); if(store.project(here)!=null) data.edit().putString(HOME+links.getString(here),here).commit(); }
        for(JSONObject one:list(there)) {
            String id=text(one,"Id"); Map<String,String> fields=fields(one); if(id.isEmpty() || !fields.containsKey("name")) continue; Project here=home(context,id);
            if(here==null && data.contains(HOME+id)) continue;
            if(here==null) for(Project other:unlinked(context)) if(here==null && Client.same(other.get("name"),fields.get("name")) && other.get("client").trim().equalsIgnoreCase(fields.getOrDefault("client",""))) here=other;
            boolean same=here!=null; if(same) for(Map.Entry<String,String> field:fields.entrySet()) same&=field.getValue().equals(here.get(field.getKey()));
            if(!same) here=store.officeProject(here==null?"":here.id,fields,text(one,"Code")); data.edit().putString(HOME+id,here.id).commit();
        }
    }

    private static synchronized void again(SharedPreferences data) throws JSONException { for(String key:data.getAll().keySet()) if(key.startsWith(BILL)) { JSONObject one=bill(data,key.substring(BILL.length())); if(one!=null) keep(data,key.substring(BILL.length()),one.put("dirty",true).put("locked",false).put("rev",0).put("status","Waiting to be sent").put("reply","")); } }

    /** Bills to send, and those deleted here that the office has not taken. */
    private static synchronized JSONArray gather(Context context,/** To send them, and not only to see whether there are any. */ boolean now) throws JSONException {
        SharedPreferences data=store(context); CobitStore store=CobitStore.of(context); JSONArray send=new JSONArray(); java.util.Set<String> there=new java.util.HashSet<>(); for(JSONObject one:list(new JSONArray(data.getString("projects","[]")))) there.add(text(one,"Id"));
        for(String key:data.getAll().keySet()) if(key.startsWith(BILL)) {
            String id=key.substring(BILL.length()); JSONObject one=bill(data,id); if(one==null) continue; boolean gone=!store.has(id);
            if(gone && one.optBoolean("locked")) { if(now) data.edit().remove(key).commit(); continue; }
            // The PC refuses everything if one bill is for a project it does not share.
            if(!gone && !one.optBoolean("dirty") || one.optBoolean("locked") || !there.contains(one.getString("project"))) continue;
            if(gone && now) keep(data,id,one.put("gone",true)); send.put(new JSONObject().put("Id",key).put("Project",one.getString("project")).put("Kind","BILL").put("By","").put("Deleted",gone).put("Locked",false).put("Payload",one.getString("payload")).put("Revision",one.optLong("rev")).put("Changed",System.currentTimeMillis()));
        }
        return send;
    }
    /** What the office has of the bills from here, and what it made of them. */
    private static synchronized void answers(Context context,JSONObject got) throws JSONException {
        SharedPreferences data=store(context);
        for(JSONObject one:list(got.getJSONArray("Records"))) {
            String key=one.getString("Id"); if(!key.startsWith(BILL) || !one.getString("Kind").equals("BILL")) continue; String id=key.substring(BILL.length()); JSONObject here=bill(data,id); if(here==null) continue; boolean lock=one.optBoolean("Locked"),deleted=one.optBoolean("Deleted");
            if(here.optBoolean("gone") && (deleted || lock)) { data.edit().remove(key).commit(); continue; }
            JSONObject content=new JSONObject(one.getString("Payload")),source=content.optJSONObject("Source"); boolean latest=source!=null && source.optLong("Sent")==here.optLong("at"); here.put("rev",one.getLong("Revision")).put("locked",lock).put("late",lock && !latest);
            // An answer is to the version it was given on. One sent here since still goes, unless the office has taken the bill.
            if(!deleted && (lock || latest)) here.put("dirty",false).put("status",text(content,"Status")).put("reply",text(content,"Reply")); else here.put("dirty",true);
            keep(data,id,here);
        }
        data.edit().putLong("since",got.getLong("Since")).commit();
    }
}
