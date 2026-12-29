package local.dashboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

/**
 * Bills and item lists on the phone, for its own screens and the PC's page alike. Every change reads the stored
 * document, alters it and writes it back in one step, so the two never overwrite each other's work.
 */
final class CobitStore {
    private static CobitStore one;
    static synchronized CobitStore of(Context context) { if(one==null) one=new CobitStore(context.getApplicationContext()); return one; }

    // Each document has an entry of its own: one that is damaged is passed over, kept, and hides no other.
    private static final String BOOK="book-", LIST="list-", PROFILE="profile", LOGO="logo", TERMS="terms", CLIENT="client-", CONTRACT="contract-", PROJECT="project-", UNITS="units", SHEET="material-";
    private final SharedPreferences data,office;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<Runnable> watchers=new CopyOnWriteArraySet<>();
    private long change=System.currentTimeMillis();
    private final Runnable backup;
    final Trades trades; final Materials materials;

    private CobitStore(Context context) {
        trades=new Trades(asset(context,"items.txt")); materials=new Materials(asset(context,"materials.txt"));
        data=Vault.open(context,"cobit"); office=Office.store(context); backup=()->DailyBackup.run(context);
        if(!data.contains(UNITS)) unitsOfLatest();
        codes(); gather();
    }

    private static String asset(Context context,String name) {
        try(java.io.InputStream from=context.getAssets().open(name)) { java.io.ByteArrayOutputStream all=new java.io.ByteArrayOutputStream(); byte[] part=new byte[8192]; for(int n;(n=from.read(part))>0;) all.write(part,0,n); return all.toString("UTF-8"); }
        catch(java.io.IOException broken) { throw new IllegalStateException(broken); }
    }

    /** Runs on the main thread after every change, wherever it was made. */
    void watch(Runnable watcher) { watchers.add(watcher); }
    void leave(Runnable watcher) { watchers.remove(watcher); }
    synchronized long change() { return change; }

    /** Lengths are typed and shown in feet and inches rather than metres, in everything that is not finalised. */
    synchronized boolean imperial() { return !"metric".equals(data.getString(UNITS,"")); }
    synchronized void setImperial(boolean on) {
        if(!data.edit().putString(UNITS,on?"imperial":"metric").commit()) throw new IllegalStateException("The phone could not store this");
        changed();
    }
    /** Until 1.6 every bill had units of its own, and a new one took those of the latest. */
    private void unitsOfLatest() {
        Cobit.Book latest=null;
        for(java.util.Map.Entry<String,?> one:data.getAll().entrySet()) if(one.getKey().startsWith(BOOK)) { Cobit.Book book=book(one.getKey().substring(BOOK.length()),(String)one.getValue()); if(book!=null && (latest==null || book.created>latest.created)) latest=book; }
        if(latest!=null) data.edit().putString(UNITS,latest.imperial?"imperial":"metric").commit();
    }

    static String id() { return UUID.randomUUID().toString(); }

    synchronized List<Cobit.Book> books() {
        List<Cobit.Book> books=stored(); for(Cobit.Book book:books) if(!Cobit.locked(book)) Cobit.subtract(book,books);
        books.sort((a,b)->Long.compare(b.created,a.created));
        return books;
    }

    /** The contractor's own first, then version 0 of each chosen trade. */
    synchronized List<Cobit.ItemList> lists() { List<Cobit.ItemList> lists=own(); for(Trades.Trade trade:trades.chosen(chosen())) lists.add(trades.list(trade.list.id)); return lists; }
    /** Null until trades are chosen, which stands for all of them. */
    private String chosen() { return profile().get("trades"); }
    List<Trades.Trade> chosenTrades() { return trades.chosen(chosen()); }
    synchronized void setTrade(String id,boolean on) {
        List<String> now=new ArrayList<>(); for(Trades.Trade one:trades.all.values()) if(one.id.equals(id)?on:chosenTrades().contains(one)) now.add(one.id);
        editProfile(profile->profile.put("trades",String.join(",",now)));
    }

    /** Newest list first, its versions together with the highest on top. */
    synchronized List<Cobit.ItemList> own() {
        List<Cobit.ItemList> lists=new ArrayList<>();
        java.util.Map<String,Long> newest=new java.util.HashMap<>();
        for(String key:data.getAll().keySet()) if(key.startsWith(LIST)) {
            Cobit.ItemList list=list(key.substring(LIST.length()));
            if(list!=null) { lists.add(list); newest.merge(list.family,list.created,Math::max); }
        }
        lists.sort((a,b)->a.family.equals(b.family)?b.version-a.version
            :newest.get(a.family).equals(newest.get(b.family))?a.family.compareTo(b.family):Long.compare(newest.get(b.family),newest.get(a.family)));
        return lists;
    }

    /** All of them, with what earlier bills have billed as it was last stored. */
    private List<Cobit.Book> stored() {
        List<Cobit.Book> books=new ArrayList<>();
        for(String key:data.getAll().keySet()) if(key.startsWith(BOOK)) { Cobit.Book book=stored(key.substring(BOOK.length())); if(book!=null) books.add(book); }
        return books;
    }
    /** Null if there is none, or it cannot be read. What earlier bills have billed is looked up anew until it is finalised, and then stays. */
    synchronized Cobit.Book book(String id) { Cobit.Book book=stored(id); if(book!=null && !Cobit.locked(book)) Cobit.subtract(book,book.net?stored():new ArrayList<>()); return book; }
    private Cobit.Book stored(String id) {
        Cobit.Book book=book(id,data.getString(BOOK+id,null));
        // A finalised one stays in the units it was finalised in.
        if(book!=null && !Cobit.locked(book)) book.imperial=imperial();
        return book==null?null:Cobit.settle(book);
    }
    private static Cobit.Book book(String id,String text) {
        if(text==null) return null;
        try {
            JSONObject from=new JSONObject(text);
            Cobit.Book book=new Cobit.Book(id,from.getLong("created")); book.saved=from.optLong("saved");
            book.work=from.getString("work"); book.client=from.getString("client"); book.number=from.getString("number");
            book.contractor=from.getString("contractor"); book.date=from.getString("date"); book.imperial=from.getBoolean("imperial");
            book.rates=from.getString("rates"); book.list=from.getString("list"); book.kind=Cobit.kind(from.optString("kind"))[0];
            book.status=Cobit.status(from.optString("status"))[0]; book.from=from.optString("from"); book.clientId=from.optString("clientId"); book.project=from.has("project")?from.optString("project"):null; book.billed=from.optString("billed"); book.sheet=from.optString("sheet"); book.taken=from.optString("taken"); book.office=from.optString("office"); book.of=from.optString("of"); book.exact=Cobit.locked(book) && from.optInt("places",3)==3; book.discount=Cobit.percent(from.optString("discount")); book.net=from.optBoolean("net"); book.deal=from.optString("deal"); book.agreement=from.optString("agreement");
            JSONArray earlier=from.optJSONArray("earlier"); if(earlier!=null) for(int i=0;i<earlier.length();i++) book.earlier.add(earlier.getString(i));
            JSONArray entries=from.getJSONArray("entries");
            for(int i=0;i<entries.length();i++) {
                JSONObject one=entries.getJSONObject(i);
                Cobit.Entry entry=new Cobit.Entry(item(one.getJSONObject("item"))); String before=one.optString("before"); if(!before.isEmpty()) entry.before=new BigDecimal(before); entry.clash=one.optBoolean("clash"); if(one.has("plan")) staged(entry,one);
                rows(entry,one.getJSONArray("rows")); book.entries.add(entry);
            }
            return book;
        } catch(JSONException | IllegalArgumentException | ArithmeticException error) { Log.w("Cobit","Could not read a bill",error); return null; }
    }

    private static void rows(Cobit.Entry entry,JSONArray rows) throws JSONException {
        for(int r=0;r<rows.length();r++) {
            JSONObject row=rows.getJSONObject(r); JSONArray cells=row.getJSONArray("cells");
            String[] values=new String[5];
            for(int c=0;c<5;c++) values[c]=cells.getString(c);
            // Throws if a figure is not one.
            Measurement.count(values[1]); for(int c=2;c<5;c++) if(!values[c].isEmpty()) new BigDecimal(values[c]);
            Cobit.Row taken=new Cobit.Row(row.getString("id"),values); taken.mark=Mark.read(row,entry.item.key,values,new int[1]); entry.rows.add(taken);
        }
    }
    private static JSONArray rows(Cobit.Entry entry) throws JSONException {
        JSONArray rows=new JSONArray(); for(Cobit.Row row:entry.rows) { JSONObject one=new JSONObject().put("id",row.id).put("cells",new JSONArray(java.util.Arrays.asList(row.cells))); row.mark.write(one); rows.put(one); } return rows;
    }
    private static void staged(Cobit.Entry entry,JSONObject from) throws JSONException {
        JSONObject past=from.optJSONObject("from"); if(past!=null) { entry.from=new Cobit.Entry(item(past.getJSONObject("item"))); entry.from.item.exact=past.optBoolean("exact"); entry.from.item.metric=past.optBoolean("metric"); rows(entry.from,past.getJSONArray("rows")); entry.in=past.getString("in"); entry.origin=past.optString("origin"); }
        entry.plan.addAll(stages(from.getJSONArray("plan"))); entry.due.addAll(words(from.getJSONArray("due"))); if(from.has("was")) entry.was=new java.util.LinkedHashSet<>(words(from.getJSONArray("was")));
        entry.agreed=Contract.quantity(from.optString("agreed")); String last=from.optString("last"),paid=from.optString("paid"); entry.last=last.isEmpty()?null:new BigDecimal(last); entry.paid=paid.isEmpty()?BigDecimal.ZERO:new BigDecimal(paid);
        entry.estimate=from.optBoolean("estimate") && entry.agreed!=null; for(Stage one:stages(from.getJSONArray("done"))) entry.done.put(one.id,one.percent);
    }
    private static JSONObject staged(JSONObject into,Cobit.Entry entry) throws JSONException {
        List<Stage> done=new ArrayList<>(); for(java.util.Map.Entry<String,BigDecimal> one:entry.done.entrySet()) done.add(new Stage(one.getKey(),"",one.getValue()));
        into.put("plan",stages(entry.plan)).put("due",new JSONArray(entry.due)).put("agreed",entry.agreed==null?"":entry.agreed.toPlainString()).put("last",entry.last==null?"":entry.last.toPlainString()).put("paid",entry.paid.toPlainString()).put("estimate",entry.estimate).put("done",stages(done));
        if(entry.from!=null) into.put("from",new JSONObject().put("in",entry.in).put("origin",entry.origin).put("item",json(entry.from.item)).put("exact",entry.from.item.exact).put("metric",entry.from.item.metric).put("rows",rows(entry.from)));
        return entry.was==null?into:into.put("was",new JSONArray(entry.was));
    }
    private static List<String> words(JSONArray from) throws JSONException { List<String> all=new ArrayList<>(); for(int i=0;i<from.length();i++) all.add(from.getString(i)); return all; }
    private static List<Stage> stages(JSONArray from) throws JSONException { List<Stage> all=new ArrayList<>(); for(int i=0;i<from.length();i++) { JSONObject one=from.getJSONObject(i); all.add(new Stage(one.getString("id"),one.getString("name"),Stage.percent(one.getString("percent")))); } return all; }
    private static JSONArray stages(List<Stage> from) throws JSONException { JSONArray all=new JSONArray(); for(Stage one:from) all.put(new JSONObject().put("id",one.id).put("name",one.name).put("percent",one.percent.toPlainString())); return all; }

    synchronized Cobit.ItemList list(String id) { return Trades.is(id)?trades.list(id):id.startsWith(Office.MARK)?agreed(contract(id)):list(id,data.getString(LIST+id,null)); }
    /** The items of an agreement from the office, to add to its bills. It is not among the lists. */
    private static Cobit.ItemList agreed(Contract from) {
        if(from==null) return null; Cobit.ItemList list=new Cobit.ItemList(from.id,from.family,from.version,from.created); list.name=from.title(); for(Contract.Line line:from.lines) list.items.add(line.item.copy()); return list;
    }
    private static Cobit.ItemList list(String id,String text) {
        if(text==null) return null;
        try {
            JSONObject from=new JSONObject(text);
            Cobit.ItemList list=new Cobit.ItemList(id,from.getString("family"),from.getInt("version"),from.getLong("created"));
            list.name=from.getString("name"); list.client=from.optString("client"); list.work=from.optString("work"); list.number=from.optString("number");
            JSONArray items=from.getJSONArray("items");
            for(int i=0;i<items.length();i++) list.items.add(item(items.getJSONObject(i)));
            return list;
        } catch(JSONException | IllegalArgumentException error) { Log.w("Cobit","Could not read a rate list",error); return null; }
    }

    /** A new bill or estimate, for the work and client of a project if one is named, with the item list of the latest one. Each of the two is numbered by itself, from 1 in every financial year. */
    synchronized Cobit.Book addBook(boolean estimate,String in) {
        Cobit.Book book=fresh(estimate); Project project=project(in); if(project!=null) { book.project=project.id; book.work=project.get("name"); book.client=project.get("client"); book.clientId=project.clientId; } write(book);
        return book;
    }
    /** Makes a bill from an estimate. Null if the estimate is gone. */
    synchronized Cobit.Book convert(String id,String kind,boolean measures) {
        Cobit.Book from=book(id);
        if(from==null || !Cobit.estimate(from)) return null;
        Cobit.Book bill=fresh(false); Cobit.convert(from,bill,measures,CobitStore::id);
        if(!kind.equals(Cobit.ESTIMATE)) bill.kind=Cobit.kind(kind)[0];
        write(bill);
        return bill;
    }
    /** A copy whose changes are marked. Null if the original is gone. */
    synchronized Cobit.Book correct(String id) {
        Cobit.Book from=book(id); if(from==null) return null;
        if(Cobit.correction(from)) throw new SiteBill.No("This is a correction copy already.");
        Cobit.Book copy=fresh(Cobit.estimate(from)); int count=1; for(Cobit.Book other:books()) if(other.number.startsWith(from.number+"-C") && other.of.equals(Cobit.label(from))) count++;
        copy.imperial=from.imperial; Cobit.correct(from,copy,count); write(copy);
        return copy;
    }
    private Cobit.Book fresh(boolean estimate) {
        Cobit.Book book=new Cobit.Book(id(),System.currentTimeMillis()); if(estimate) book.kind=Cobit.ESTIMATE; book.net=!estimate;
        List<Cobit.Book> before=books(); before.removeIf(other->!other.office.isEmpty()); List<Cobit.ItemList> lists=lists();
        book.imperial=imperial();
        book.date=LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString(); int number=0;
        for(Cobit.Book other:before) if(Cobit.estimate(other)==estimate && Cobit.year(other.date).equals(Cobit.year(book.date)) && other.number.matches("\\d{1,8}")) number=Math.max(number,Integer.parseInt(other.number));
        book.number=String.valueOf(number+1);
        Cobit.ItemList list=before.isEmpty()?null:list(before.get(0).list);
        // Version 0 only if there is no doubt which trade it is.
        if(list==null && !lists.isEmpty() && (!Trades.is(lists.get(0).id) || lists.size()==1)) list=lists.get(0);
        if(list!=null) Cobit.apply(book,list);
        return book;
    }

    synchronized Cobit.ItemList addList() {
        String id=id();
        Cobit.ItemList list=new Cobit.ItemList(id,id,1,System.currentTimeMillis());
        write(list);
        return list;
    }

    /** Null if the list is gone. */
    synchronized Cobit.ItemList duplicate(String id) {
        Cobit.ItemList list=list(id);
        if(list==null) return null;
        Cobit.ItemList next=Cobit.duplicate(list,lists(),id(),System.currentTimeMillis());
        write(next);
        return next;
    }

    /** False if the bill is gone. Nothing is written when the change throws, which it does for a finalised bill. */
    synchronized boolean editBook(String id,Consumer<Cobit.Book> change) {
        Cobit.Book book=book(id);
        if(book==null) return false;
        if(Cobit.locked(book)) throw new Cobit.Finalised();
        if(taken(book)) throw new Cobit.Sealed(Office.TAKEN);
        String client=book.client; change.accept(book);
        if(!book.client.equals(client)) book.clientId=clientId(book.client);
        write(book);
        return true;
    }
    synchronized boolean setStatus(String id,String status) {
        Cobit.Book book=book(id);
        if(book==null) return false;
        boolean locked=Cobit.locked(book); book.status=Cobit.status(status)[0]; if(!Cobit.locked(book)) book.exact=false;
        if(Cobit.locked(book)!=locked) book.billed=locked?"":Client.block(book.client,book.clientId.isEmpty()?null:client(book.clientId));
        write(book);
        return true;
    }
    synchronized boolean editList(String id,Consumer<Cobit.ItemList> change) {
        Cobit.ItemList list=Trades.is(id) || id.startsWith(Office.MARK)?null:list(id);
        if(list==null) return false;
        change.accept(list); write(list);
        return true;
    }

    // Clients

    /** By name. */
    synchronized List<Client> clients() {
        List<Client> clients=new ArrayList<>();
        for(String key:data.getAll().keySet()) if(key.startsWith(CLIENT)) { Client client=client(key.substring(CLIENT.length())); if(client!=null) clients.add(client); }
        clients.sort((a,b)->a.name().compareToIgnoreCase(b.name()));
        return clients;
    }
    synchronized Client client(String id) { return client(id,data.getString(CLIENT+id,null)); }
    private static Client client(String id,String text) {
        if(text==null) return null;
        try {
            JSONObject from=new JSONObject(text); Client client=new Client(id,from.getLong("created"));
            for(String[] field:Client.FIELDS) client.fields.put(field[0],from.optString(field[0]));
            return client;
        } catch(JSONException error) { Log.w("Cobit","Could not read a client",error); return null; }
    }
    /** The client of this name, or empty if there is none in the list. */
    synchronized String clientId(String name) { for(Client client:clients()) if(Client.same(client.get("name"),name)) return client.id; return ""; }

    /** Adds a client or changes one. A new name goes into everything of theirs that is not finalised; what already has the name becomes theirs. */
    synchronized String saveClient(String id,java.util.Map<String,String> typed) {
        Client client=id.isEmpty()?new Client(id(),System.currentTimeMillis()):client(id);
        if(client==null) return null;
        String before=client.get("name"); java.util.Map<String,String> was=new java.util.HashMap<>(client.fields); client.fields.putAll(typed); String name=client.get("name");
        put(CLIENT+client.id,with(new JSONObject(client.fields),client.created));
        if(name.isEmpty()) return client.id;
        for(Cobit.Book book:books()) {
            boolean theirs=book.clientId.equals(client.id) || book.clientId.isEmpty() && (Client.same(book.client,name) || Client.same(book.client,before));
            if(!theirs || book.clientId.equals(client.id) && book.client.equals(name)) continue;
            book.clientId=client.id; if(!Cobit.locked(book)) book.client=name; write(book);
        }
        for(Project project:projects()) {
            if(!project.clientId.equals(client.id) && !(project.clientId.isEmpty() && (Client.same(project.get("client"),name) || Client.same(project.get("client"),before)))) continue;
            project.clientId=client.id; project.fields.put("client",name); write(project);
        }
        for(Contract contract:contracts()) {
            boolean theirs=contract.clientId.equals(client.id) || contract.clientId.isEmpty() && (Client.same(contract.get("client"),name) || Client.same(contract.get("client"),before));
            if(!theirs) continue;
            contract.clientId=client.id;
            if(!contract.locked()) {
                contract.fields.put("client",name);
                // What was typed into the contract itself stays.
                for(String field:PLACE) if(contract.get(field).isEmpty() || contract.get(field).equals(was.get(field))) contract.fields.put(field,client.get(field));
            }
            write(contract);
        }
        if(!before.isEmpty() && !before.equals(name)) for(Cobit.ItemList list:own()) if(Client.same(list.client,before)) { list.client=name; write(list); }
        return client.id;
    }
    private static JSONObject with(JSONObject fields,long created) { try { return fields.put("created",created); } catch(JSONException impossible) { throw new IllegalStateException(impossible); } }
    /** Their projects, bills and contracts keep the name. */
    synchronized void deleteClient(String id) {
        for(Cobit.Book book:books()) if(book.clientId.equals(id)) { book.clientId=""; write(book); }
        for(Contract contract:contracts()) if(contract.clientId.equals(id)) { contract.clientId=""; write(contract); }
        for(Project project:projects()) if(project.clientId.equals(id)) { project.clientId=""; write(project); }
        data.edit().remove(CLIENT+id).commit(); changed();
    }

    // Projects

    /** Newest first. */
    synchronized List<Project> projects() {
        List<Project> projects=new ArrayList<>(); for(String key:data.getAll().keySet()) if(key.startsWith(PROJECT)) { Project project=project(key.substring(PROJECT.length())); if(project!=null) projects.add(project); }
        projects.sort((a,b)->a.created==b.created?b.code.compareTo(a.code):Long.compare(b.created,a.created)); return projects;
    }
    /** Null if there is none of this id. */
    synchronized Project project(String id) { return id==null || id.isEmpty()?null:project(id,data.getString(PROJECT+id,null)); }
    private static Project project(String id,String text) {
        if(text==null) return null;
        try {
            JSONObject from=new JSONObject(text); Project project=new Project(id,from.getLong("created")); project.code=from.getString("code"); project.clientId=from.optString("clientId"); if(Project.status(from.optString("status"))!=null) project.status=from.getString("status");
            for(String[] field:Project.FIELDS) project.fields.put(field[0],from.optString(field[0])); return project;
        } catch(JSONException error) { Log.w("Cobit","Could not read a project",error); return null; }
    }
    private void write(Project project) {
        try { put(PROJECT+project.id,with(new JSONObject(project.fields),project.created).put("code",project.code).put("clientId",project.clientId).put("status",project.status)); }
        catch(JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    /** Adds a project or changes one, and returns its id; null if it is gone. What is filed under it keeps its own name of work. */
    synchronized String saveProject(String id,java.util.Map<String,String> typed) {
        Project project=id.isEmpty()?new Project(id(),System.currentTimeMillis()):project(id); if(project==null) return null; if(linked(id)) throw new SiteBill.No(Office.THERE);
        if(id.isEmpty()) project.code=SiteBill.code(LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString(),contracts(),projects());
        project.fields.putAll(typed); project.clientId=clientId(project.get("client")); write(project); return project.id;
    }
    synchronized void setProjectStatus(String id,String status) { Project project=project(id); if(project==null || Project.status(status)==null) return; project.status=status; write(project); }
    /** What was filed under it stays, under no project. */
    synchronized void deleteProject(String id) {
        for(Cobit.Book book:stored()) if(id.equals(book.project)) { book.project=""; keep(book); }
        for(Contract contract:contracts()) if(id.equals(contract.project)) { contract.project=""; write(contract); }
        for(Materials.Sheet sheet:sheets()) if(id.equals(sheet.project)) { sheet.project=""; write(sheet); }
        data.edit().remove(PROJECT+id).commit(); changed();
    }
    /** Files a bill or an estimate under another project, or none. Nothing in it changes, so a finalised one can be filed too. */
    synchronized boolean fileBook(String id,String project) { Cobit.Book book=stored(id); if(book==null) return false; book.project=project; keep(book); return true; }
    synchronized boolean fileSheet(String id,String project) { Materials.Sheet sheet=sheet(id); if(sheet==null) return false; sheet.project=project; write(sheet); return true; }
    /** All versions of the contract go. They take the code of the project, unless one is finalised: its rate list may be at the site with the code it has. */
    synchronized boolean fileContract(String id,String to) {
        Contract contract=contract(id); if(contract==null) return false; Project project=project(to); List<Contract> versions=versions(contract.family); boolean agreed=false; for(Contract one:versions) agreed|=one.locked();
        for(Contract one:versions) { one.project=project==null?"":project.id; if(project!=null && !agreed) one.code=project.code; write(one); }
        return true;
    }
    /** Gives every contract from before there were projects its own, once. Bills and material lists are only offered to one, see Project.like. */
    private void gather() {
        boolean old=false; for(java.util.Map.Entry<String,?> one:data.getAll().entrySet()) old|=one.getKey().startsWith(CONTRACT) && !String.valueOf(one.getValue()).contains("\"project\":");
        if(!old) return;
        List<Contract> contracts=contracts(),filed=new ArrayList<>(); for(Project one:Project.gather(contracts,projects(),filed,CobitStore::id)) write(one); for(Contract one:filed) write(one);
    }

    // Contracts

    /** Newest first, the versions of one together with the highest on top. */
    synchronized List<Contract> contracts() {
        List<Contract> contracts=new ArrayList<>(); java.util.Map<String,Long> newest=new java.util.HashMap<>();
        for(String key:data.getAll().keySet()) if(key.startsWith(CONTRACT)) {
            Contract contract=contract(key.substring(CONTRACT.length()));
            if(contract!=null) { contracts.add(contract); newest.merge(contract.family,contract.created,Math::max); }
        }
        contracts.sort((a,b)->a.family.equals(b.family)?b.version-a.version
            :newest.get(a.family).equals(newest.get(b.family))?a.family.compareTo(b.family):Long.compare(newest.get(b.family),newest.get(a.family)));
        return contracts;
    }
    synchronized List<Contract> versions(String family) { List<Contract> all=contracts(); all.removeIf(one->!one.family.equals(family)); return all; }
    /** The levels changed since the version before, or null if this is the first there is. */
    synchronized List<String> changes(Contract contract) {
        for(Contract one:versions(contract.family)) if(one.version<contract.version) return contract.changes(one);
        return null;
    }
    synchronized Contract contract(String id) { return contract(id,data.getString(CONTRACT+id,null)); }
    private static Contract contract(String id,String text) {
        if(text==null) return null;
        try {
            JSONObject from=new JSONObject(text);
            Contract contract=new Contract(id,from.getString("family"),from.getInt("version"),from.getLong("created"));
            contract.type=Contract.type(from.getString("type"))[0]; contract.status=Cobit.status(from.getString("status"))[0]; contract.date=from.getString("date"); contract.clientId=from.optString("clientId"); contract.discount=Cobit.percent(from.optString("discount")); contract.from=from.optString("from"); contract.code=from.optString("code"); contract.project=from.has("project")?from.optString("project"):null;
            JSONObject fields=from.getJSONObject("fields"); for(String[] field:Contract.FIELDS) contract.fields.put(field[0],fields.optString(field[0]));
            JSONArray lines=from.getJSONArray("lines"),materials=from.getJSONArray("materials"),clauses=from.getJSONArray("clauses");
            for(int i=0;i<lines.length();i++) { JSONObject one=lines.getJSONObject(i); contract.lines.add(new Contract.Line(item(one.getJSONObject("item")),Contract.quantity(one.getString("quantity")))); }
            for(int i=0;i<materials.length();i++) { JSONObject one=materials.getJSONObject(i); contract.materials.add(new Contract.Material(one.getString("id"),one.getString("name"),one.getString("grade"),one.getBoolean("byClient"))); }
            for(int i=0;i<clauses.length();i++) { JSONObject one=clauses.getJSONObject(i); contract.clauses.add(new Contract.Clause(one.getString("id"),one.getString("title"),one.getString("text"))); }
            JSONArray stages=from.optJSONArray("stages"); if(stages!=null) contract.stages.addAll(stages(stages));
            boolean exact=contract.locked() && from.optInt("places",3)==3; for(Contract.Line line:contract.lines) line.item.exact=exact;
            return contract;
        } catch(JSONException | IllegalArgumentException error) { Log.w("Cobit","Could not read an agreement",error); return null; }
    }
    private void write(Contract contract) {
        try {
            JSONArray lines=new JSONArray(),materials=new JSONArray(),clauses=new JSONArray();
            for(Contract.Line one:contract.lines) lines.put(new JSONObject().put("item",json(one.item)).put("quantity",one.quantity==null?"":one.quantity.toPlainString()));
            for(Contract.Material one:contract.materials) materials.put(new JSONObject().put("id",one.id).put("name",one.name).put("grade",one.grade).put("byClient",one.byClient));
            for(Contract.Clause one:contract.clauses) clauses.put(new JSONObject().put("id",one.id).put("title",one.title).put("text",one.text));
            boolean exact=false; for(Contract.Line line:contract.lines) exact|=line.item.exact;
            put(CONTRACT+contract.id,new JSONObject().put("places",exact?3:2).put("created",contract.created).put("family",contract.family).put("version",contract.version).put("type",contract.type).put("status",contract.status).put("date",contract.date)
                .put("clientId",contract.clientId).put("discount",Cobit.percent(contract.discount)).put("from",contract.from).put("code",contract.code).put("project",contract.project).put("fields",new JSONObject(contract.fields)).put("lines",lines).put("materials",materials).put("clauses",clauses).put("stages",stages(contract.stages)));
        } catch(JSONException impossible) { throw new IllegalStateException(impossible); }
    }

    /** A new contract with the usual materials and terms of its type; with the work and quantities of an estimate, or those of a project, if one is named. */
    synchronized Contract addContract(String type,String estimate,String in) {
        String id=id(); Contract contract=new Contract(id,id,1,System.currentTimeMillis());
        contract.type=Contract.type(type)[0]; contract.template(CobitStore::id); contract.date=LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        int number=0;
        for(Contract other:contracts()) if(Cobit.year(other.date).equals(Cobit.year(contract.date)) && other.get("number").matches("\\d{1,8}")) number=Math.max(number,Integer.parseInt(other.get("number")));
        contract.fields.put("number",String.valueOf(number+1)); contract.code=SiteBill.code(contract.date,contracts(),projects());
        Cobit.Book from=estimate.isEmpty()?null:book(estimate); Project project=project(from!=null && from.project!=null && !from.project.isEmpty()?from.project:in);
        if(project!=null) { contract.project=project.id; contract.code=project.code; contract.fields.put("work",project.get("name")); contract.fields.put("site",project.get("site").isEmpty()?project.get("location"):project.get("site")); contract.fields.put("client",project.get("client")); contract.clientId=project.clientId; fill(contract); }
        if(from!=null) {
            contract.from=Cobit.label(from); contract.discount=from.discount; contract.fields.put("work",from.work); contract.fields.put("client",from.client); contract.clientId=from.clientId; fill(contract);
            for(Cobit.Entry entry:from.entries) { Cobit.Sum sum=Cobit.sum(entry); contract.lines.add(new Contract.Line(entry.item.copy(),sum.wrong>0 || sum.quantity.signum()<=0?null:sum.quantity)); }
        }
        write(contract);
        return contract;
    }
    /** The fields of a contract that come with its client. */
    private static final String[] PLACE={"address","registration"};
    /** Puts the address and registration of its client into a contract that has none. */
    private void fill(Contract contract) {
        Client client=contract.clientId.isEmpty()?null:client(contract.clientId); if(client==null) return;
        for(String field:PLACE) if(contract.get(field).isEmpty()) contract.fields.put(field,client.get(field));
    }
    /** False if it is gone. A finalised one is not changed, but can have a next version. */
    synchronized boolean editContract(String id,Consumer<Contract> change) {
        Contract contract=contract(id); if(contract==null) return false; if(contract.office()) throw new SiteBill.No(THERE);
        if(contract.locked()) throw new Cobit.Finalised();
        java.util.Map<String,String> was=new java.util.HashMap<>(contract.fields); Client before=contract.clientId.isEmpty()?null:client(contract.clientId); change.accept(contract);
        if(!contract.get("client").equals(was.get("client"))) {
            contract.clientId=clientId(contract.get("client")); boolean listed=!contract.clientId.isEmpty();
            // Another client does not live at the address of the first. One typed for a client who is not in the list stays while the name is put right.
            for(String field:PLACE) if(contract.get(field).equals(was.get(field)) && (listed || before!=null && contract.get(field).equals(before.get(field)))) contract.fields.put(field,"");
            fill(contract);
        }
        write(contract);
        return true;
    }
    synchronized boolean setContractStatus(String id,String status) {
        Contract contract=contract(id); if(contract==null) return false; if(contract.office()) throw new SiteBill.No(THERE);
        contract.status=Cobit.status(status)[0]; if(!contract.locked()) for(Contract.Line line:contract.lines) line.item.exact=false; write(contract);
        return true;
    }
    /** The next version of this contract, as a draft. Null if it is gone. */
    synchronized Contract nextVersion(String id) {
        Contract contract=contract(id); if(contract==null) return null; if(contract.office()) throw new SiteBill.No(THERE);
        Contract next=new Contract(id(),contract.family,versions(contract.family).get(0).version+1,System.currentTimeMillis()); next.take(contract);
        write(next);
        return next;
    }
    /** Until 1.8 contracts had no project code. They get theirs in the order they were made. */
    private void codes() {
        List<Contract> all=contracts(); all.sort((a,b)->Long.compare(a.created,b.created));
        for(Contract one:all) if(one.code.isEmpty()) {
            for(Contract other:all) if(other.family.equals(one.family) && !other.code.isEmpty()) one.code=other.code;
            if(one.code.isEmpty()) one.code=SiteBill.code(one.date,all,projects());
            write(one);
        }
    }

    // Measurements from the site

    /** What a file of measurements comes to: the bill as it would be, the one it would replace the measurements of, and the contract. */
    static final class Arrival { Contract contract,newer; Cobit.Book before,bill; }
    /** Changes nothing. Throws, with a message for the user, if the file cannot be billed here. */
    synchronized Arrival arrival(SiteFile file) {
        Arrival here=new Arrival(); List<Contract> all=contracts(); here.contract=SiteBill.contract(file,all); here.newer=SiteBill.newer(here.contract,all);
        for(Cobit.Book book:books()) if(book.sheet.equals(file.sheet)) here.before=book;
        if(here.before!=null && Cobit.locked(here.before)) throw new SiteBill.No("These measurements are billed already, in "+Cobit.label(here.before)+", which is finalised."); if(here.before!=null && taken(here.before)) throw new SiteBill.No(Office.TAKEN);
        if(here.before==null) { here.bill=fresh(false); here.bill.net=false; SiteBill.fill(here.bill,here.contract,file); }
        else { here.bill=book(here.before.id); SiteBill.measure(here.bill,here.contract,file); }
        if(file.correction()) {
            Cobit.Book first=null; for(Cobit.Book book:books()) if(book.sheet.equals(file.of)) first=book;
            here.bill.of=first==null?"measurements not billed here":Cobit.label(first);
            if(first!=null && here.before==null) { int count=1; for(Cobit.Book other:books()) if(other.of.equals(here.bill.of)) count++; here.bill.kind=first.kind; here.bill.net=first.net; here.bill.number=first.number+"-C"+count; }
        }
        Cobit.settle(here.bill); Cobit.subtract(here.bill,stored());
        return here;
    }
    /** Makes the bill, or puts the measurements into the one made from an earlier copy, and returns it. */
    synchronized Cobit.Book receive(SiteFile file) { Cobit.Book bill=arrival(file).bill; write(bill); return bill; }

    // Bills from another app

    /** What a CSV file comes to: the bills it would make, what to know of each, and why others are left out. */
    static final class Import { final List<Cobit.Book> books=new ArrayList<>(); final List<List<String>> notes=new ArrayList<>(); final List<String> left=new ArrayList<>(),about=new ArrayList<>(); }
    /** Changes nothing. Throws, with a message for the user, if the file cannot be read. */
    synchronized Import imported(byte[] bytes,String name) {
        LocalDate today=LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")); BillFile file=BillFile.read(bytes,name,imperial(),today,CobitStore::id); Import all=new Import(); all.about.addAll(file.notes);
        List<Cobit.Book> here=books(); List<Project> projects=projects(); List<Client> clients=clients(); long now=System.currentTimeMillis(); int at=0;
        for(BillFile.Bill one:file.bills) {
            Cobit.Book book=one.book; String called=(book.number.isEmpty()?Cobit.kind(book.kind)[2]+" without a number":Cobit.label(book))+(book.client.isEmpty()?"":", "+book.client); if(!one.wrong.isEmpty()) { all.left.add(called+": "+one.wrong); continue; }
            boolean twice=false,like=false; for(Cobit.Book other:here) if(!book.number.isEmpty() && Cobit.estimate(other)==Cobit.estimate(book) && other.office.isEmpty() && other.number.equalsIgnoreCase(book.number)) { if(other.date.equals(book.date) && other.client.trim().equalsIgnoreCase(book.client.trim())) twice=true; else like|=Cobit.year(other.date).equals(Cobit.year(book.date)); }
            if(twice) { all.left.add(called+": it is here already."); continue; } if(like) one.notes.add("Another "+(Cobit.estimate(book)?"estimate":"bill")+" of that year has this number too.");
            if(book.number.isEmpty()) { int last=0; List<Cobit.Book> known=new ArrayList<>(here); known.addAll(all.books); for(Cobit.Book other:known) if(Cobit.estimate(other)==Cobit.estimate(book) && Cobit.year(other.date).equals(Cobit.year(book.date)) && other.number.matches("\\d{1,8}")) last=Math.max(last,Integer.parseInt(other.number)); book.number=String.valueOf(last+1); one.notes.add("It has no number, so it gets the next one."); }
            // It stands among the bills by its own date, not by when it came here, so that a new bill still follows the latest one made here.
            Cobit.Book dated=new Cobit.Book(book.id,Math.min(now,LocalDate.parse(book.date).atTime(12,0).atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli())+at++); dated.number=book.number; dated.date=book.date; dated.kind=book.kind; dated.work=book.work; dated.client=book.client; dated.from=book.from; dated.discount=book.discount; dated.imperial=book.imperial; dated.project=null; dated.entries.addAll(book.entries);
            for(Client client:clients) if(Client.same(client.get("name"),book.client)) dated.clientId=client.id; int fits=0; for(Project project:projects) if(Client.same(project.get("name"),book.work)) { fits++; dated.project=project.id; } if(fits!=1) dated.project=null;
            all.books.add(dated); all.notes.add(one.notes);
        }
        return all;
    }
    /** Keeps the bills of the file, all of them or none, as drafts or as finalised. Returns how many. */
    synchronized int take(byte[] bytes,String name,boolean finalised) {
        Import all=imported(bytes,name); if(all.books.isEmpty()) return 0; SharedPreferences.Editor edit=data.edit(); long now=System.currentTimeMillis();
        for(Cobit.Book book:all.books) { if(finalised) { book.status="final"; book.billed=Client.block(book.client,book.clientId.isEmpty()?null:client(book.clientId)); } book.saved=now; edit.putString(BOOK+book.id,json(book).toString()); }
        if(!edit.commit()) throw new IllegalStateException("The phone could not store this"); changed(); return all.books.size();
    }

    // Agreements from COBIT on the PC

    private static final String THERE="This agreement comes from COBIT on the PC, and is changed there.";
    synchronized boolean has(String book) { return data.contains(BOOK+book); }
    /** Whether the office has this bill in its books, so that nothing in it changes here. */
    synchronized boolean taken(Cobit.Book book) { return !book.office.isEmpty() && Office.taken(office,book.id); }
    /** Keeps an agreement as a finalised contract, a new version of it as the next. False if it is here already. */
    synchronized boolean agree(String family,String id,String from,Project project,java.util.Map<String,String> fields,List<Contract.Line> lines) {
        if(data.contains(CONTRACT+id)) return false; List<Contract> before=versions(family); Contract contract=new Contract(id,family,before.isEmpty()?1:before.get(0).version+1,System.currentTimeMillis());
        contract.type="item"; contract.status="final"; contract.date=LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString(); contract.from=from; contract.code=before.isEmpty()?project.code:before.get(0).code; contract.project=before.isEmpty()?project.id:before.get(0).project;
        contract.fields.putAll(fields); contract.clientId=clientId(contract.get("client")); fill(contract); contract.lines.addAll(lines); write(contract); return true;
    }
    /** Whether COBIT on the PC has this project, so that its details are changed there. */
    synchronized boolean linked(String project) { return Office.linked(office,project); }
    /** The project here for one of the PC: a new one if the id is empty, with the code it has there if no other has it here. */
    synchronized Project officeProject(String id,java.util.Map<String,String> fields,String code) {
        Project project=project(id); boolean fresh=project==null; if(fresh) { project=new Project(id(),System.currentTimeMillis()); project.code=SiteBill.code(LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString(),contracts(),projects()); }
        if(fresh && code.matches("[A-Za-z0-9/-]{1,20}")) { boolean used=false; for(Project one:projects()) used|=one.code.equalsIgnoreCase(code); for(Contract one:contracts()) used|=one.code.equalsIgnoreCase(code); if(!used) project.code=code; }
        project.fields.putAll(fields); project.clientId=clientId(project.get("client")); write(project); return project;
    }
    /** The contractor's own agreements in a project that are paid in stages, each as it stands. */
    synchronized List<Contract> ofStages(String project) {
        List<Contract> all=new ArrayList<>(); java.util.Set<String> families=new java.util.HashSet<>();
        if(!project.isEmpty()) for(Contract one:contracts()) if(families.add(one.family) && project.equals(one.project)) { Contract now=Contract.standing(versions(one.family)); if(now.staged()) all.add(now); } return all;
    }
    /** A bill by the payment schedule of this contract, for the stage that is complete: for these items, or all it is open for if null. Without a stage, none is billed yet. Null if the contract is gone. */
    synchronized Cobit.Book stageBill(String id,String stage,java.util.Collection<String> items) {
        boolean last=stage.equals(Cobit.FINAL); Cobit.Book book=staged(id,last?Cobit.FINAL:"running"); if(book==null) return null;
        if(last) { if(Cobit.closed(book.deal,stored())) throw new SiteBill.No("This agreement has its final bill already."); Cobit.finish(book); } else if(!stage.isEmpty()) Cobit.complete(book,stage,items); write(book); return book(book.id);
    }
    /** Whether this contract has its final bill. */
    synchronized boolean closed(String id) { Contract contract=contract(id); return contract!=null && Cobit.closed(contract.family,stored()); }
    /** What to warn of when a bill by stages was made; empty if nothing. */
    synchronized String twice(Cobit.Book book) { String other=Cobit.twice(book,stored()); return other.isEmpty()?"":other+" has this work as measured. Check that it is not billed twice."; }
    /** The stages of this contract that are still to be billed; null if the contract is gone. */
    synchronized List<Cobit.Phase> phases(String id) { Cobit.Book book=staged(id,"running"); return book==null?null:Cobit.phases(book); }
    /** A new bill by the payment schedule of this contract, in its finalised version if it has one, with all its items and none of their stages. It is not kept yet. */
    private Cobit.Book staged(String id,String kind) {
        Contract contract=contract(id); if(contract==null) return null; contract=Contract.standing(versions(contract.family)); if(!contract.staged()) throw new SiteBill.No(contract.label()+" has no payment schedule."); if(contract.lines.isEmpty()) throw new SiteBill.No("This agreement has no items yet. Add them under Rates.");
        Cobit.Book book=fresh(false); book.kind=kind; book.work=contract.get("work"); book.client=contract.get("client"); book.clientId=contract.clientId; book.project=contract.project; book.discount=contract.discount; Cobit.follow(book,contract); Cobit.subtract(book,stored()); return book;
    }
    /** Gives a bill the items, rates and payment schedule of its agreement as it stands now, and returns what that is called; null if it is gone. */
    synchronized String follow(String id) {
        Cobit.Book book=book(id); Contract now=book==null || book.deal.isEmpty()?null:Contract.standing(versions(book.deal)); if(now==null) return null; if(!now.staged()) throw new SiteBill.No(now.label()+" has no payment schedule any more.");
        editBook(id,one->{ Cobit.follow(one,now); one.discount=now.discount; }); return now.label();
    }

    /** The agreements of a project that came from COBIT on the PC, each in its latest version. Only a bill made from one can go back there. */
    synchronized List<Contract> ofOffice(String project) {
        List<Contract> all=new ArrayList<>(); java.util.Set<String> families=new java.util.HashSet<>();
        if(!project.isEmpty()) for(Contract one:contracts()) if(one.office() && families.add(one.family) && project.equals(one.project)) all.add(one); return all;
    }
    /** A bill by the latest version of an agreement, with no items yet. Null if it is gone. */
    synchronized Cobit.Book officeBill(String family,int least) {
        List<Contract> versions=versions(family); if(versions.isEmpty()) return null; Contract contract=versions.get(0); Cobit.Book book=fresh(false); int number=Math.max(1,least);
        for(Cobit.Book other:books()) if(other.office.equals(family) && other.number.matches("\\d{1,8}")) number=Math.max(number,Integer.parseInt(other.number)+1);
        book.number=String.valueOf(number); book.work=contract.get("work"); book.client=contract.get("client"); book.clientId=contract.clientId; book.project=contract.project; book.office=family; book.net=false; Cobit.apply(book,list(contract.id)); write(book); return book;
    }
    /** Gives a bill the rates of the latest version of its agreement. Returns how many of its items are not in that. */
    synchronized int current(String id) {
        Cobit.Book book=book(id); if(book==null || book.office.isEmpty()) return 0; List<Contract> versions=versions(book.office); if(versions.isEmpty()) return 0;
        int[] missing={0}; editBook(id,one->missing[0]=Cobit.apply(one,list(versions.get(0).id))); return missing[0];
    }


    synchronized void deleteContract(String id) { data.edit().remove(CONTRACT+id).commit(); changed(); }

    // Material lists

    synchronized List<Materials.Sheet> sheets() {
        List<Materials.Sheet> sheets=new ArrayList<>(); for(String key:data.getAll().keySet()) if(key.startsWith(SHEET)) { Materials.Sheet sheet=sheet(key.substring(SHEET.length())); if(sheet!=null) sheets.add(sheet); }
        sheets.sort((a,b)->Long.compare(b.created,a.created)); return sheets;
    }
    synchronized Materials.Sheet sheet(String id) { return sheet(id,data.getString(SHEET+id,null)); }
    private static Materials.Sheet sheet(String id,String text) {
        if(text==null) return null;
        try {
            JSONObject from=new JSONObject(text); Materials.Sheet sheet=new Materials.Sheet(id,from.getLong("created"));
            sheet.trade=from.optString("trade"); sheet.work=from.optString("work"); sheet.client=from.optString("client"); sheet.clientId=from.optString("clientId"); sheet.project=from.has("project")?from.optString("project"):null; sheet.number=from.optString("number"); sheet.date=from.optString("date");
            JSONArray lines=from.getJSONArray("lines");
            for(int i=0;i<lines.length();i++) {
                JSONObject one=lines.getJSONObject(i); Materials.Line line=new Materials.Line(one.getString("id"),one.optString("kind"));
                line.name=one.getString("name"); line.unit=one.optString("unit"); line.standard=one.optString("standard"); line.make=one.optString("make"); line.model=one.optString("model"); line.note=one.optString("note"); line.quantity=Contract.quantity(one.optString("quantity"));
                JSONArray specs=one.getJSONArray("specs"); for(int s=0;s<specs.length();s++) line.specs.put(specs.getJSONArray(s).getString(0),specs.getJSONArray(s).getString(1)); sheet.lines.add(line);
            }
            return sheet;
        } catch(JSONException | IllegalArgumentException error) { Log.w("Cobit","Could not read a material list",error); return null; }
    }
    private void write(Materials.Sheet sheet) {
        try {
            JSONArray lines=new JSONArray();
            for(Materials.Line one:sheet.lines) { JSONArray specs=new JSONArray(); for(java.util.Map.Entry<String,String> spec:one.specs.entrySet()) specs.put(new JSONArray().put(spec.getKey()).put(spec.getValue()));
                lines.put(new JSONObject().put("id",one.id).put("kind",one.kind).put("name",one.name).put("unit",one.unit).put("standard",one.standard).put("make",one.make).put("model",one.model).put("note",one.note).put("quantity",one.quantity==null?"":one.quantity.toPlainString()).put("specs",specs)); }
            put(SHEET+sheet.id,new JSONObject().put("created",sheet.created).put("trade",sheet.trade).put("work",sheet.work).put("client",sheet.client).put("clientId",sheet.clientId).put("project",sheet.project).put("number",sheet.number).put("date",sheet.date).put("lines",lines));
        } catch(JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    /** An empty list, for the work and client of a contract or else a project, if there is one. */
    synchronized Materials.Sheet addSheet(Contract contract,String in) {
        Materials.Sheet sheet=new Materials.Sheet(id(),System.currentTimeMillis()); int number=0; for(Materials.Sheet other:sheets()) if(other.number.matches("\\d{1,8}")) number=Math.max(number,Integer.parseInt(other.number));
        sheet.number=String.valueOf(number+1); sheet.date=LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString(); if(contract!=null) { sheet.work=contract.get("work"); sheet.client=contract.get("client"); sheet.clientId=contract.clientId; sheet.project=contract.project; }
        Project project=contract==null?project(in):null; if(project!=null) { sheet.project=project.id; sheet.work=project.get("name"); sheet.client=project.get("client"); sheet.clientId=project.clientId; }
        write(sheet); return sheet;
    }
    synchronized boolean editSheet(String id,Consumer<Materials.Sheet> change) { Materials.Sheet sheet=sheet(id); if(sheet==null) return false; change.accept(sheet); sheet.clientId=clientId(sheet.client); write(sheet); return true; }
    synchronized void deleteSheet(String id) { data.edit().remove(SHEET+id).commit(); changed(); }

    /** Every field of Cobit.PROFILE, empty if not filled in. Until there is a profile, the name on the latest bill serves. */
    synchronized java.util.Map<String,String> profile() {
        java.util.Map<String,String> profile=new java.util.LinkedHashMap<>();
        String text=data.getString(PROFILE,null);
        JSONObject from=new JSONObject();
        if(text!=null) try { from=new JSONObject(text); } catch(JSONException error) { Log.w("Cobit","Could not read the profile",error); }
        for(String[] field:Cobit.PROFILE) profile.put(field[0],from.optString(field[0]));
        if(from.has("trades")) profile.put("trades",from.optString("trades"));
        if(text==null) for(Cobit.Book book:books()) if(!book.contractor.isEmpty()) { profile.put("name",book.contractor); break; }
        return profile;
    }
    synchronized void editProfile(Consumer<java.util.Map<String,String>> change) {
        java.util.Map<String,String> profile=profile();
        change.accept(profile); put(PROFILE,new JSONObject(profile));
    }

    /** The contractor's logo as a PNG or JPEG file, or null. */
    synchronized byte[] logo() {
        String text=data.getString(LOGO,null);
        try { return text==null?null:Base64.decode(text,Base64.NO_WRAP); } catch(IllegalArgumentException error) { Log.w("Cobit","Could not read the logo",error); return null; }
    }
    /** Changes with every other logo; empty without one. */
    synchronized String logoVersion() { String text=data.getString(LOGO,null); return text==null?"":Integer.toHexString(text.hashCode()); }
    synchronized void setLogo(byte[] file) {
        SharedPreferences.Editor edit=data.edit();
        if(file==null) edit.remove(LOGO); else edit.putString(LOGO,Base64.encodeToString(file,Base64.NO_WRAP));
        if(!edit.commit()) throw new IllegalStateException("The phone could not store this");
        changed();
    }

    /** The terms and conditions of a quotation, one after another. */
    synchronized List<String> terms() {
        List<String> terms=new ArrayList<>(); String text=data.getString(TERMS,null);
        if(text!=null) try { JSONArray from=new JSONArray(text); for(int i=0;i<from.length();i++) terms.add(from.getString(i)); return terms; }
        catch(JSONException error) { Log.w("Cobit","Could not read the terms",error); terms.clear(); }
        terms.addAll(java.util.Arrays.asList(Cobit.TERMS));
        return terms;
    }
    /** Empty ones are left out. */
    synchronized void setTerms(List<String> terms) {
        JSONArray kept=new JSONArray(); for(String term:terms) if(!term.trim().isEmpty()) kept.put(term.trim());
        if(!data.edit().putString(TERMS,kept.toString()).commit()) throw new IllegalStateException("The phone could not store this");
        changed();
    }

    synchronized void deleteBook(String id) { data.edit().remove(BOOK+id).commit(); changed(); }
    synchronized void deleteList(String id) { data.edit().remove(LIST+id).commit(); changed(); }

    /** Everything as it is stored, for a backup. A damaged document goes along as it is. */
    synchronized JSONObject documents() throws JSONException {
        JSONObject all=new JSONObject();
        for(java.util.Map.Entry<String,?> entry:data.getAll().entrySet()) if(document(entry.getKey())) all.put(entry.getKey(),entry.getValue());
        return all;
    }

    /** Puts these in place of every bill, list and the profile. Changes nothing if any of them is not a document. */
    synchronized boolean replace(JSONObject documents) throws JSONException {
        SharedPreferences.Editor edit=data.edit();
        boolean clients=false,contracts=false,sheets=false,projects=false;
        for(java.util.Iterator<String> keys=documents.keys();keys.hasNext();) { String key=keys.next(); clients|=key.startsWith(CLIENT); contracts|=key.startsWith(CONTRACT); sheets|=key.startsWith(SHEET); projects|=key.startsWith(PROJECT); }
        // A backup without a profile, a logo, terms, clients or contracts leaves the ones here alone.
        for(String key:data.getAll().keySet()) if(document(key) && (key.startsWith(BOOK) || key.startsWith(LIST) || key.startsWith(CLIENT) && clients || key.startsWith(SHEET) && sheets || key.startsWith(CONTRACT) && contracts || key.startsWith(PROJECT) && (projects || contracts) || documents.has(key))) edit.remove(key);
        for(java.util.Iterator<String> keys=documents.keys();keys.hasNext();) {
            String key=keys.next(); Object text=documents.get(key);
            if(!document(key) || !(text instanceof String)) return false;
            edit.putString(key,(String)text);
        }
        boolean done=edit.commit();
        if(done && !documents.has(UNITS)) unitsOfLatest();
        if(done) { codes(); gather(); }
        changed();
        return done;
    }
    /** What a stored document is: bill, estimate, list or company, damaged, or empty if it is none of COBIT's. */
    static String what(String key,String text) {
        if(!document(key)) return "";
        if(key.startsWith(BOOK)) { Cobit.Book book=book(key.substring(BOOK.length()),text); return book==null?"damaged":Cobit.estimate(book)?"estimate":"bill"; }
        if(key.startsWith(LIST)) return list(key.substring(LIST.length()),text)==null?"damaged":"list";
        if(key.startsWith(CLIENT)) return client(key.substring(CLIENT.length()),text)==null?"damaged":"client";
        if(key.startsWith(CONTRACT)) return contract(key.substring(CONTRACT.length()),text)==null?"damaged":"contract";
        if(key.startsWith(PROJECT)) return project(key.substring(PROJECT.length()),text)==null?"damaged":"project";
        if(key.startsWith(SHEET)) return sheet(key.substring(SHEET.length()),text)==null?"damaged":"material list";
        return key.equals(UNITS)?"setting":"company";
    }
    private static boolean document(String key) { return key.startsWith(BOOK) || key.startsWith(LIST) || key.startsWith(CLIENT) || key.startsWith(CONTRACT) || key.startsWith(SHEET) || key.startsWith(PROJECT) || key.equals(PROFILE) || key.equals(LOGO) || key.equals(TERMS) || key.equals(UNITS); }
    /** The same for as long as nothing is changed; empty while there is nothing worth a backup. */
    synchronized String mark() {
        java.util.TreeMap<String,Object> all=new java.util.TreeMap<>(data.getAll()); all.keySet().removeIf(key->!document(key));
        if(all.isEmpty() || all.size()==1 && all.containsKey(UNITS)) return "";
        try { return Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(all.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)),Base64.NO_WRAP); }
        catch(java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private void changed() { tell(); main.removeCallbacks(backup); main.postDelayed(backup,5*60*1000); }
    /** Has the pages drawn again, for news that is not in any document. */
    synchronized void tell() { change++; for(Runnable watcher:watchers) main.post(watcher); }

    private void write(Cobit.Book book) {
        // One that is finalised stays as it was; what is noted beside it, such as the client's place in the list, is no change to it.
        Cobit.Book before=Cobit.locked(book)?book(book.id,data.getString(BOOK+book.id,null)):null; if(before==null || !Cobit.locked(before)) book.saved=System.currentTimeMillis();
        keep(book);
    }
    /** Stores it without noting a save, for what is no change to the bill itself. */
    private void keep(Cobit.Book book) { put(BOOK+book.id,json(book)); }
    private static JSONObject json(Cobit.Book book) {
        try {
            JSONArray entries=new JSONArray();
            for(Cobit.Entry entry:book.entries) {
                JSONObject kept=new JSONObject().put("item",json(entry.item)).put("before",entry.before==null?"":entry.before.toPlainString()).put("clash",entry.clash).put("rows",rows(entry)); entries.put(entry.staged()?staged(kept,entry):kept);
            }
            return new JSONObject().put("created",book.created).put("saved",book.saved).put("work",book.work).put("client",book.client).put("number",book.number)
                .put("contractor",book.contractor).put("date",book.date).put("imperial",book.imperial).put("rates",book.rates).put("list",book.list).put("kind",book.kind).put("status",book.status).put("from",book.from).put("clientId",book.clientId).put("project",book.project).put("billed",book.billed).put("sheet",book.sheet).put("taken",book.taken).put("office",book.office).put("of",book.of).put("places",book.exact?3:2).put("discount",Cobit.percent(book)).put("net",book.net).put("earlier",new JSONArray(book.earlier)).put("deal",book.deal).put("agreement",book.agreement).put("entries",entries);
        } catch(JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    private void write(Cobit.ItemList list) {
        try {
            JSONArray items=new JSONArray();
            for(Cobit.Item item:list.items) items.put(json(item));
            put(LIST+list.id,new JSONObject().put("created",list.created).put("family",list.family).put("version",list.version).put("name",list.name).put("client",list.client).put("work",list.work).put("number",list.number).put("items",items));
        } catch(JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    private void put(String key,JSONObject document) {
        if(!data.edit().putString(key,document.toString()).commit()) throw new IllegalStateException("The phone could not store this");
        changed();
    }

    private static JSONObject json(Cobit.Item item) throws JSONException {
        JSONObject one=new JSONObject().put("key",item.key).put("name",item.name).put("unit",item.unit).put("rate",item.rate==null?"":item.rate.toPlainString());
        if(!item.shape.plain()) one.put("form",item.shape.form).put("fixed",new JSONArray(java.util.Arrays.asList(item.shape.fixed)));
        if(item.given>0) one.put("given",item.given); return item.round==0?one:one.put("round",item.round);
    }
    private static Cobit.Item item(JSONObject from) throws JSONException {
        Cobit.Item item=new Cobit.Item(from.getString("key"));
        item.name=from.getString("name"); item.unit=from.getString("unit"); item.rate=Cobit.rate(from.getString("rate")); item.shape=SiteFile.shape(from); item.round=from.optInt("round"); item.given=Math.max(0,Math.min(3,from.optInt("given")));
        return item;
    }
}
