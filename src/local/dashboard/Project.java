package local.dashboard;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One job for one client. Its estimates, contracts, bills and material lists are filed under it, and keep their own names of work. */
final class Project {
    /** In the order they are asked for: the stored name and the one shown. */
    static final String[][] FIELDS={{"name","Project name"},{"number","Project code"},{"client","Client"},{"location","Location"},{"site","Site address"}};

    static final String[][] STATUSES={{"running","Running"},{"completed","Completed"}};
    /** Null if it is no status of a project. */
    static String[] status(String name) { for(String[] status:STATUSES) if(status[0].equals(name)) return status; return null; }

    final String id; final long created; String status="running";
    /** The contractor's own code, given once. Agreements take it, and the site engineer enters it with the measurements. */ String code="";
    /** The client in the client list, if they are in it. */ String clientId="";
    final Map<String,String> fields=new LinkedHashMap<>();
    Project(String id,long created) { this.id=id; this.created=created; for(String[] field:FIELDS) fields.put(field[0],""); }
    String get(String field) { return fields.getOrDefault(field,""); }
    String name() { return get("name").isEmpty()?"Project "+code:get("name"); }

    /** The one with this id, or null. */
    static Project of(String id,List<Project> all) { if(id!=null && !id.isEmpty()) for(Project one:all) if(one.id.equals(id)) return one; return null; }

    /**
     * Until 2.9 there were no projects, but every contract had a project code. Each such contract gets its project, all its versions the same one.
     * Returns the projects made, which `all` has too; the contracts changed are added to `filed`.
     */
    static List<Project> gather(List<Contract> contracts,List<Project> all,List<Contract> filed,java.util.function.Supplier<String> ids) {
        List<Project> made=new ArrayList<>(); List<Contract> oldest=new ArrayList<>(contracts); oldest.sort((a,b)->Long.compare(a.created,b.created));
        for(Contract one:oldest) {
            if(one.project!=null) continue;
            for(Contract other:contracts) if(one.project==null && other.family.equals(one.family)) one.project=other.project;
            if(one.project==null) for(Project other:all) if(one.project==null && !one.code.isEmpty() && other.code.equals(one.code)) one.project=other.id;
            if(one.project==null) {
                // The latest version says best what the work is called.
                Contract latest=one; for(Contract other:contracts) if(other.family.equals(one.family) && other.version>latest.version) latest=other;
                Project project=new Project(ids.get(),one.created); project.code=one.code; project.clientId=latest.clientId;
                project.fields.put("name",latest.title()); project.fields.put("client",latest.get("client")); project.fields.put("site",latest.get("site"));
                all.add(project); made.add(project); one.project=project.id;
            }
            filed.add(one);
        }
        return made;
    }
    /**
     * The project that something made before there were projects seems to belong to: the one with the code it was measured by, or else the only one
     * with this work and client, by its own name or that of a contract in it. Empty if none or more than one fits. It is offered, and never done by itself.
     */
    static String like(String work,String client,String clientId,String from,List<Contract> contracts,List<Project> all) {
        for(Project one:all) if(!one.code.isEmpty() && (from.equals(one.code) || from.startsWith(one.code+","))) return one.id;
        java.util.Set<String> found=new java.util.HashSet<>();
        for(Project one:all) if(fits(work,client,clientId,one.get("name"),one.get("client"),one.clientId)) found.add(one.id);
        for(Contract one:contracts) if(of(one.project,all)!=null && fits(work,client,clientId,one.get("work"),one.get("client"),one.clientId)) found.add(one.project);
        return found.size()==1?found.iterator().next():"";
    }
    private static boolean fits(String work,String client,String clientId,String theirWork,String theirClient,String theirId) {
        return Client.same(work,theirWork) && (!clientId.isEmpty() && clientId.equals(theirId) || client.trim().equalsIgnoreCase(theirClient.trim()));
    }
    /** What was never put in a project, nor in none, is asked about. */
    static String like(Cobit.Book book,List<Contract> contracts,List<Project> all) { return book.project!=null?"":like(book.work,book.client,book.clientId,book.from,contracts,all); }
    static String like(Materials.Sheet sheet,List<Contract> contracts,List<Project> all) { return sheet.project!=null?"":like(sheet.work,sheet.client,sheet.clientId,"",contracts,all); }

    /** What a project comes to. */
    static final class Sum {
        /** Null while no contract has quantities. */ BigDecimal value; BigDecimal billed=BigDecimal.ZERO;
        /** Bills not finalised, items without an amount in those that are, contracts without a value, those not finalised, and all. */ int waiting,open,unvalued,draft,contracts;
        BigDecimal balance() { return value==null?null:value.subtract(billed); }
        boolean over() { return value!=null && balance().signum()<0; }
        /** What the figures leave out; empty if nothing. */
        String note() {
            List<String> all=new ArrayList<>();
            if(contracts==0) all.add("There is no agreement yet."); else if(value==null) all.add("The agreement has no quantities to work out a value from.");
            else if(unvalued>0) all.add(unvalued==1?"1 agreement has no quantities, so its value is not counted.":unvalued+" agreements have no quantities, so their value is not counted.");
            if(draft>0) all.add(draft==1?"1 agreement is not finalised yet.":draft+" agreements are not finalised yet.");
            if(waiting>0) all.add(waiting==1?"1 bill is not finalised and not counted.":waiting+" bills are not finalised and not counted.");
            if(open>0) all.add(open==1?"1 item in a finalised bill has no amount.":open+" items in finalised bills have no amount.");
            return String.join(" ",all);
        }
    }
    /**
     * Of each contract the latest finalised version counts, or the latest there is. The finalised bills count, each once: its latest finalised
     * correction copy stands in for it.
     */
    static Sum sum(String id,List<Contract> contracts,List<Cobit.Book> books) {
        Sum sum=new Sum(); Map<String,Contract> stands=new LinkedHashMap<>();
        for(Contract one:contracts) if(id.equals(one.project)) {
            Contract now=stands.get(one.family); if(now==null || (one.locked()!=now.locked()?one.locked():one.version>now.version)) stands.put(one.family,one);
        }
        sum.contracts=stands.size();
        for(Contract one:stands.values()) { Cobit.Total total=one.total(); if(!one.locked()) sum.draft++; if(total==null) sum.unvalued++; else sum.value=(sum.value==null?BigDecimal.ZERO:sum.value).add(total.amount); }
        List<Cobit.Book> mine=new ArrayList<>(); for(Cobit.Book book:books) if(id.equals(book.project) && !Cobit.estimate(book)) mine.add(book);
        Map<String,Cobit.Book> counts=new LinkedHashMap<>(); java.util.Set<String> bills=new java.util.HashSet<>();
        for(Cobit.Book book:mine) {
            // A copy goes with its original, or with the other copies if that is gone.
            String of=book.id; if(Cobit.correction(book)) { of=book.of+"/"+book.number.replaceAll("-C\\d+$",""); for(Cobit.Book other:mine) if(!Cobit.correction(other) && Cobit.corrects(book,other)) of=other.id; }
            bills.add(of); if(!Cobit.locked(book)) continue;
            Cobit.Book now=counts.get(of); if(now==null || (Cobit.correction(book)!=Cobit.correction(now)?Cobit.correction(book):book.created>now.created)) counts.put(of,book);
        }
        sum.waiting=bills.size()-counts.size();
        for(Cobit.Book book:counts.values()) { Cobit.Total total=Cobit.total(book); sum.billed=sum.billed.add(total.amount); sum.open+=total.open; }
        return sum;
    }
}
