package local.dashboard;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Contracts from before there were projects get theirs, and codes stay apart. */
public final class ProjectTest {
    private static void is(Object want,Object got) { if(!String.valueOf(want).equals(String.valueOf(got))) throw new AssertionError("expected "+want+" but got "+got); }
    private static Contract contract(String id,String family,int version,String code,String work,String client,String project) {
        Contract one=new Contract(id,family,version,version+family.charAt(0)*100); one.code=code; one.fields.put("work",work); one.fields.put("client",client); one.fields.put("site","Site "+family); one.project=project; return one;
    }
    private static Contract agreed(String id,String family,int version,String status,String quantity) {
        Contract one=contract(id,family,version,"P26001","House","Client","p"); one.status=status; Cobit.Item item=new Cobit.Item("wall"); item.name="Wall"; item.unit="Nos"; item.rate=new BigDecimal("100.00"); one.lines.add(new Contract.Line(item,Contract.quantity(quantity))); return one;
    }
    private static Cobit.Book bill(String id,String project,String number,String status,String nos) {
        Cobit.Book one=new Cobit.Book(id,Long.parseLong(id)); one.project=project; one.number=number; one.status=status; one.date="2026-12-"+(10+one.created); one.work="House"; one.client="Client"; one.net=true;
        Cobit.Item item=new Cobit.Item("wall"); item.name="Wall"; item.unit="Nos"; item.rate=new BigDecimal("100.00"); Cobit.Entry entry=new Cobit.Entry(item); entry.rows.add(new Cobit.Row("r"+id,"Wall",nos,"","","")); one.entries.add(entry); return one;
    }
    private static Cobit.Book copy(String id,Cobit.Book of,int count,String status,String nos) { Cobit.Book one=bill(id,of.project,of.number+"-C"+count,status,nos); one.of=Cobit.label(of); one.net=false; return one; }
    private static void sum(String want,List<Contract> contracts,Cobit.Book... books) { Project.Sum sum=Project.sum("p",contracts,Arrays.asList(books)); is(want,sum.value+" "+sum.billed+" "+sum.balance()+" "+sum.waiting); }
    /** What a project comes to. The figures are worked out by hand. */
    private static void figures() {
        Contract first=agreed("a1","a",1,"final","10"),next=agreed("a2","a",2,"final","20"),draft=agreed("a3","a",3,"draft","30"),labour=agreed("b1","b",1,"draft","5"),other=agreed("c1","c",1,"final","99"); other.project="q";
        // The latest finalised version stands for each, in whatever order they come.
        for(List<Contract> all:Arrays.asList(Arrays.asList(first,next,draft,labour,other),Arrays.asList(other,draft,labour,next,first))) { sum("2500.00 0 2500.00 0",all); is("1 agreement is not finalised yet.",Project.sum("p",all,new ArrayList<>()).note()); }
        is("There is no agreement yet.",Project.sum("p",new ArrayList<>(),new ArrayList<>()).note()); is(null,Project.sum("p",new ArrayList<>(),new ArrayList<>()).balance()); is(null,Project.sum("p",Arrays.asList(agreed("a1","a",1,"final","")),new ArrayList<>()).value);
        List<Contract> one=Arrays.asList(first); Cobit.Book b1=bill("1","p","1","final","4"),b2=bill("2","p","2","final","7"),b3=bill("3","p","3","draft","9"),away=bill("4","q","1","final","50"),loose=bill("5",null,"9","final","50"),estimate=bill("6","p","1","final","70"); estimate.kind=Cobit.ESTIMATE;
        // The second bill measures all to date, 7, of which 4 were billed before.
        Cobit.subtract(b2,Arrays.asList(b1,b2,b3)); sum("1000.00 700.00 300.00 1",one,b1,b2,b3,away,loose,estimate);
        Cobit.Book fixed=copy("7",b1,1,"final","5"),again=copy("8",b1,2,"final","6"),making=copy("9",b1,3,"draft","1");
        sum("1000.00 500.00 500.00 0",one,b1,making,fixed); sum("1000.00 600.00 400.00 0",one,again,b1,making,fixed); sum("1000.00 400.00 600.00 0",one,making,b1); sum("1000.00 600.00 400.00 0",one,fixed,again); sum("1000.00 0 1000.00 1",one,making);
        Cobit.Book large=bill("1","p","1","final","15"); sum("1000.00 1500.00 -500.00 0",one,large); is(true,Project.sum("p",one,Arrays.asList(large)).over()); is(false,Project.sum("p",one,Arrays.asList(b1)).over());
        is("Running",Project.status("running")[1]); is(null,Project.status("final"));
    }
    public static void main(String[] args) {
        Contract a1=contract("a1","a",1,"P26001","House","Client",null),a2=contract("a2","a",2,"P26001","House, two floors","Client",null),b=contract("b1","b",1,"P26002","Shop","Other",null),none=contract("c1","c",1,"P26003","Shed","Client","");
        List<Contract> all=Arrays.asList(a2,a1,b,none),filed=new ArrayList<>(); List<Project> projects=new ArrayList<>(); int[] id={0};
        List<Project> made=Project.gather(all,projects,filed,()->"p"+ ++id[0]);
        // One for all versions, called what the latest is, with the code the engineer may have; one that was put in none stays there.
        is(2,made.size()); is(2,projects.size()); is(3,filed.size()); is(a1.project,a2.project); is("House, two floors",made.get(0).name()); is("P26001",made.get(0).code); is("Site a",made.get(0).get("site")); is("P26002",made.get(1).code); is("",none.project); is("P26001",a2.code);
        // Not twice, and a next version joins the others.
        Contract a3=contract("a3","a",3,"P26001","House","Client",null),again=contract("d1","d",1,"P26002","Shop","Other",null); filed.clear(); is(0,Project.gather(Arrays.asList(a3,a2,a1,b,none,again),projects,filed,()->"x").size()); is(a1.project,a3.project); is(b.project,again.project); is(2,filed.size());
        // Bills find theirs by work and client, unless it is in doubt.
        is(b.project,Project.like("shop","other","","",all,projects)); is("",Project.like("Shop","Client","","",all,projects)); is("",Project.like("","Client","","",all,projects)); is("",Project.like("Shed","Client","","",all,projects));
        // The code it was measured by says more than names, and the project may have a name of its own.
        is(a1.project,Project.like("Shop","Other","","P26001, Ground floor",all,projects)); is("",Project.like("","","","P260011",all,projects)); made.get(1).fields.put("name","Corner shop"); is(b.project,Project.like("Corner shop","Other","","",all,projects)); is(b.project,Project.like("Shop","Other","","",all,projects));
        Project second=new Project("elsewhere",0); second.code="P26009"; projects.add(second); Contract twin=contract("e1","e",1,"P26009","Shop","Other","elsewhere"); is("",Project.like("Shop","Other","","",Arrays.asList(b,twin),projects)); projects.remove(second);
        // Asked about once: not what is in a project, nor what was put in none.
        Cobit.Book old=bill("1",null,"1","final","1"); old.work="Shop"; old.client="Other"; is(b.project,Project.like(old,all,projects)); old.project=""; is("",Project.like(old,all,projects)); old.project="p1"; is("",Project.like(old,all,projects));
        Materials.Sheet sheet=new Materials.Sheet("m",0); sheet.work="Shop"; sheet.client="Other"; sheet.project=null; is(b.project,Project.like(sheet,all,projects)); sheet.project=""; is("",Project.like(sheet,all,projects)); figures();
        // A new code is apart from those of contracts and projects alike.
        Project far=new Project("z",0); far.code="P26011"; projects.add(far); is("P26012",SiteBill.code("2026-12-26",all,projects)); is("P26004",SiteBill.code("2026-12-26",all,new ArrayList<>())); is("Project P26011",far.name());
        // What is made from another stays in its project.
        Cobit.Book estimate=new Cobit.Book("q",0),bill=new Cobit.Book("r",0); estimate.kind=Cobit.ESTIMATE; estimate.project="p1"; Cobit.convert(estimate,bill,false,()->"i"); is("p1",bill.project); Contract next=new Contract("n","a",4,0); next.take(a2); is(a2.project,next.project);
        is("p1",Project.of("p1",projects).id); is(null,Project.of("",projects)); is(null,Project.of(null,projects));
        System.out.println("Projects: OK");
    }
}
