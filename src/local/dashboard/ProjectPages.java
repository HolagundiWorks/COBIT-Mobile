package local.dashboard;

import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.LinearLayout.LayoutParams;
import android.widget.TextView;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The projects on the phone, and one of them with everything filed under it. */
final class ProjectPages {
    private final CobitView view;
    private final CobitStore store;
    /** The project on show. */
    String open;

    ProjectPages(CobitView view) { this.view=view; store=view.store; }

    void list(LinearLayout body) {
        List<Project> projects=store.projects(); List<Cobit.Book> books=store.books(); List<Contract> contracts=store.contracts(); List<Materials.Sheet> sheets=store.sheets();
        if(projects.isEmpty()) body.addView(Popup.empty(view.activity,"ic_project","No projects yet","Add one, then make its estimates, agreements, bills and material lists inside it."));
        for(Project one:projects) {
            int bills=0,estimates=0; java.util.Set<String> agreed=new java.util.HashSet<>();
            for(Cobit.Book book:books) if(one.id.equals(book.project)) { if(Cobit.estimate(book)) estimates++; else bills++; } for(Contract contract:contracts) if(one.id.equals(contract.project)) agreed.add(contract.family);
            int maybe=0; for(Cobit.Book book:books) if(one.id.equals(Project.like(book,contracts,projects))) maybe++; for(Materials.Sheet sheet:sheets) if(one.id.equals(Project.like(sheet,contracts,projects))) maybe++;
            List<String> has=new ArrayList<>(); if(estimates>0) has.add(count(estimates,"estimate")); if(!agreed.isEmpty()) has.add(count(agreed.size(),"agreement")); if(bills>0) has.add(count(bills,"bill")); if(maybe>0) has.add(maybe+" may belong here");
            Project.Sum sum=Project.sum(one.id,contracts,books);
            view.line(body,one.name(),about(one)+(has.isEmpty()?"":"\n"+String.join("  ·  ",has)),sum.value==null?"":money(sum.value),"",one.status,()->view.showProject(one.id));
        }
    }
    private static String money(BigDecimal amount) { return "₹ "+Cobit.money(amount); }
    private static String count(int count,String one) { return count+" "+one+(count==1?"":"s"); }
    private static String place(Project one) { return one.get("location").isEmpty()?one.get("site"):one.get("location"); }
    private static String about(Project one) { return one.code+(one.get("client").isEmpty()?"":"  ·  "+one.get("client"))+(place(one).isEmpty()?"":"  ·  "+place(one)); }

    /** False if none is open. */
    boolean show() {
        Project project=store.project(open);
        if(project==null) { open=null; return false; }
        LinearLayout header=view.heading(project.name(),about(project),()->read(project.id));
        if(!store.linked(project.id)) header.addView(view.action("Edit",Md.PRIMARY,()->edit(project.id,null,null)),new LayoutParams(-2,view.dp(Md.TOUCH)));
        header.addView(view.icon("ic_more","More",Md.ON_SURFACE_VARIANT,()->view.menu(project.name(),new String[]{"Edit details","Delete project"},()->edit(project.id,null,null),
            ()->Popup.confirm(view.activity,"Delete this project?","Its estimates, agreements, bills and material lists stay, under no project.","Keep","Delete",()->{ open=null; store.deleteProject(project.id); }))),new LayoutParams(view.dp(Md.TOUCH),view.dp(Md.TOUCH)));
        LinearLayout strip=view.strip(); strip.addView(new View(view.activity),new LayoutParams(0,1,1)); view.stamp(strip,project.status,()->status(project.id));
        List<Project> projects=store.projects(); List<Cobit.Book> books=store.books(); List<Contract> agreed=store.contracts(); List<Materials.Sheet> lists=store.sheets(); Project.Sum sum=Project.sum(project.id,agreed,books);
        LinearLayout all=view.column(),figures=view.column(),maybe=view.column(); List<Runnable> joins=new ArrayList<>();
        figure(figures,"Agreement value",sum.value==null?"Not known":money(sum.value),sum.value==null?Md.ON_SURFACE_VARIANT:Md.ON_SURFACE); figure(figures,"Billed so far",money(sum.billed),Md.ON_SURFACE);
        if(sum.value!=null) figure(figures,sum.over()?"Billed over the agreement":"Balance",money(sum.balance().abs()),sum.over()?Md.ERROR:Md.PRIMARY);
        all.addView(view.surface(figures),new LayoutParams(-1,-2));
        if(!sum.note().isEmpty()) { TextView under=view.label(sum.note(),Type.CAPTION,Md.ON_SURFACE_VARIANT,400); CobitView.most(under,5); under.setPadding(view.dp(4),view.dp(8),view.dp(4),0); all.addView(under); }
        LinearLayout estimates=view.column(),contracts=view.column(),bills=view.column(),sheets=view.column(); String family="";
        for(Cobit.Book book:books) {
            boolean here=project.id.equals(book.project); if(!here && !project.id.equals(Project.like(book,agreed,projects))) continue;
            Cobit.Total total=Cobit.total(book); Runnable join=()->store.fileBook(book.id,project.id); if(!here) joins.add(join);
            view.line(!here?maybe:Cobit.estimate(book)?estimates:bills,book.work.isEmpty()?Cobit.label(book):book.work,Cobit.label(book)+"  ·  "+BillPdf.day(book.date),"₹ "+Cobit.money(total.amount),total.open>0?total.open+" "+Cobit.open(book):"",book.status,here?()->view.showBill(book.id):()->join(Cobit.label(book),join,()->store.fileBook(book.id,""),()->view.showBill(book.id)));
        }
        // The latest version of each, as in the list of contracts.
        for(Contract contract:agreed) if(project.id.equals(contract.project) && !contract.family.equals(family)) {
            family=contract.family; view.line(contracts,contract.title(),contract.label()+"  ·  "+Contract.type(contract.type)[1]+"  ·  "+BillPdf.day(contract.date),contract.value(),"",contract.status,()->view.showContract(contract.id));
        }
        for(Materials.Sheet sheet:lists) {
            boolean here=project.id.equals(sheet.project); if(!here && !project.id.equals(Project.like(sheet,agreed,projects))) continue;
            Runnable join=()->store.fileSheet(sheet.id,project.id); if(!here) joins.add(join);
            view.line(here?sheets:maybe,sheet.work.isEmpty()?sheet.label():sheet.work,sheet.label()+(sheet.trade.isEmpty()?"":"  ·  "+sheet.trade)+"  ·  "+BillPdf.day(sheet.date),MaterialPages.count(sheet),"",here?()->view.showMaterials(sheet.id):()->join(sheet.label(),join,()->store.fileSheet(sheet.id,""),()->view.showMaterials(sheet.id)));
        }
        part(all,"Estimates",estimates); part(all,"Agreements",contracts); part(all,"RA bills",bills); part(all,"Materials needed",sheets);
        if(estimates.getChildCount()+contracts.getChildCount()+bills.getChildCount()+sheets.getChildCount()==0) all.addView(Popup.empty(view.activity,"ic_project","Nothing in this project yet","Tap New to make an estimate, an agreement, a bill or a material list for it."));
        if(!joins.isEmpty()) {
            LinearLayout head=view.row(); head.setGravity(Gravity.BOTTOM); head.addView(Popup.section(view.activity,"May belong here"),new LayoutParams(0,-2,1));
            if(joins.size()>1) head.addView(view.action("Add all",Md.PRIMARY,()->Popup.confirm(view.activity,"Put all "+joins.size()+" in this project?","Finalised bills then count in its figures. Nothing in the documents changes.","Not now","Add all",()->{ for(Runnable one:joins) one.run(); })),new LayoutParams(-2,view.dp(Md.TOUCH)));
            all.addView(head); all.addView(view.surface(maybe),new LayoutParams(-1,-2));
        }
        view.addPage(all,"New",()->make(project.id));
        return true;
    }
    private void figure(LinearLayout body,String name,String amount,int color) {
        if(body.getChildCount()>0) body.addView(view.rule(),new LayoutParams(-1,view.dp(1)));
        LinearLayout line=view.row(); line.setGravity(Gravity.CENTER_VERTICAL); line.setMinimumHeight(view.dp(Md.TOUCH)); line.addView(view.label(name,Type.BODY,Md.ON_SURFACE_VARIANT,400),new LayoutParams(0,-2,1)); line.addView(view.label(amount,Type.TITLE,color,600)); body.addView(line,new LayoutParams(-1,-2));
    }
    /** For something that only seems to belong here. What is said not to is not asked about again. */
    private void join(String label,Runnable join,Runnable none,Runnable show) { view.menu(label,new String[]{"Put in this project","It belongs to no project","Open"},join,none,show); }
    private void status(String id) {
        String[] names=new String[Project.STATUSES.length]; Runnable[] actions=new Runnable[names.length];
        for(int i=0;i<names.length;i++) { String[] one=Project.STATUSES[i]; names[i]=one[1]; actions[i]=()->store.setProjectStatus(id,one[0]); }
        view.menu("Status",names,actions);
    }
    private void part(LinearLayout all,String name,LinearLayout rows) { if(rows.getChildCount()==0) return; all.addView(Popup.section(view.activity,name)); all.addView(view.surface(rows),new LayoutParams(-1,-2)); }
    private void make(String project) {
        view.menu("New in this project",new String[]{"Estimate","Agreement","Bill","Material list"},()->view.newBook(true,project),()->view.newContract(project),()->bill(project),()->view.materials().make(null,project));
    }
    /** From the agreement of the PC if the project has one, so that the bill can go back there. One that is paid in stages is offered too. */
    void bill(String project) {
        List<Contract> from=store.ofOffice(project),paid=store.ofStages(project);
        if(!paid.isEmpty()) {
            List<String> names=new ArrayList<>(); List<Runnable> actions=new ArrayList<>(); for(Contract one:paid) { names.add("A completed stage of "+one.label()); actions.add(()->view.stageBill(one)); }
            for(Contract one:from) { names.add(one.title()+"  ·  "+one.label()); actions.add(()->view.officeBill(one)); } names.add("Other work, as measured"); actions.add(()->view.newBook(false,project));
            view.menu("What does this bill?",names.toArray(new String[0]),actions.toArray(new Runnable[0])); return;
        }
        if(from.isEmpty()) { view.newBook(false,project); return; } if(from.size()==1) { view.officeBill(from.get(0)); return; }
        String[] names=new String[from.size()]; Runnable[] actions=new Runnable[names.length]; for(int i=0;i<names.length;i++) { Contract one=from.get(i); names[i]=one.title()+"  ·  "+one.label(); actions[i]=()->view.officeBill(one); }
        view.menu("Bill for which agreement?",names,actions);
    }

    /** The details, only read; Edit opens them for writing. */
    private void read(String id) {
        Project project=store.project(id); if(project==null) return; String[] names=new String[Project.FIELDS.length+1],values=new String[names.length];
        for(int i=0;i<names.length-1;i++) { names[i]=Project.FIELDS[i][1]; values[i]=project.get(Project.FIELDS[i][0]); } names[names.length-1]="Our code"; values[names.length-1]=project.code;
        FormEditor.read(view.activity,"Project details",names,values,store.linked(id)?null:()->edit(id,null,null));
    }
    /** Asks for the details of this project, or of a new one if the id is empty, which starts with `begin` if there is any. `then` gets the project once stored. */
    void edit(String id,String[] begin,Consumer<Project> then) {
        if(!id.isEmpty() && store.linked(id)) { Md.toast(view,Office.THERE); return; }
        Project project=id.isEmpty()?new Project("",0):store.project(id); if(project==null) return;
        String[] names=new String[Project.FIELDS.length],values=new String[names.length];
        for(int i=0;i<names.length;i++) { names[i]=Project.FIELDS[i][1]; values[i]=project.get(Project.FIELDS[i][0]); if(begin!=null) for(int at=0;at<begin.length;at++) if(new String[]{"name","client","site"}[at].equals(Project.FIELDS[i][0])) values[i]=begin[at]; }
        FormEditor.show(view.activity,id.isEmpty()?"New project":"Project details",names,values,false,"Choose client",fields->view.clients().choose(client->fields[2].setText(client.get("name"))),typed->{
            if(typed[0].isEmpty()) { Md.toast(view,"A project needs a name"); return; }
            Map<String,String> fields=new HashMap<>(); for(int i=0;i<typed.length;i++) fields.put(Project.FIELDS[i][0],typed[i]);
            String saved=store.saveProject(id,fields); if(then!=null && saved!=null) then.accept(store.project(saved));
        });
    }

    /** Which project something is for: one of the list, a new one, which starts with `begin`, or none. `then` gets its id, or nothing. */
    void choose(String title,String now,String[] begin,Consumer<String> then) {
        LinearLayout body=view.column(); Dialog[] page={null};
        for(Project one:store.projects()) view.line(body,one.name(),about(one),one.id.equals(now)?"Now":"","",()->{ page[0].dismiss(); then.accept(one.id); });
        view.line(body,"No project","It can be put in one later","","",()->{ page[0].dismiss(); then.accept(""); });
        page[0]=Popup.page(view.activity,title,view.plainScroll(view.surface(body)),Popup.close("Close"),Popup.run("New project",Popup.FILLED,()->edit("",begin,project->then.accept(project.id))));
    }
    /** Its name, for the details of what is filed under it. */
    String name(String id) { Project project=store.project(id); return project==null?"":project.name(); }
}
