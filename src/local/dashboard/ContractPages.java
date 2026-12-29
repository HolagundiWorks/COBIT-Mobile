package local.dashboard;

import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.LinearLayout.LayoutParams;
import android.widget.TextView;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

/** The contracts on the phone. One is edited a level at a time: the client, the rates, the materials, the terms or the payment schedule. */
final class ContractPages {
    private final CobitView view;
    private final CobitStore store;
    private static final String THERE="This agreement comes from COBIT on the PC, and is changed there.";
    /** The contract on show, and its level. */
    String open; int level;

    ContractPages(CobitView view) { this.view=view; store=view.store; }

    /** The latest version of each. */
    void list(LinearLayout body) {
        List<Contract> contracts=store.contracts(); String family="";
        if(contracts.isEmpty()) body.addView(Popup.empty(view.activity,"ic_contract","No agreements yet","Choose a type, and the usual materials and terms are filled in for you to edit."));
        for(Contract one:contracts) {
            if(one.family.equals(family)) continue;
            family=one.family;
            view.line(body,one.title(),about(one),one.value(),"",one.status,()->{ open=one.id; level=0; view.refresh(); });
        }
    }
    private static String about(Contract one) { return one.label()+"  ·  "+one.code+"  ·  "+Contract.type(one.type)[1]+"  ·  "+BillPdf.day(one.date)+(one.get("client").isEmpty()?"":"  ·  "+one.get("client")); }

    /** Asks for the type and makes one, from an estimate or in a project if its id is given. */
    void make(String estimate,String project) {
        String[] names=new String[Contract.TYPES.length]; Runnable[] actions=new Runnable[names.length];
        for(int i=0;i<names.length;i++) {
            String[] type=Contract.TYPES[i]; names[i]=type[1];
            actions[i]=()->{ String id=store.addContract(type[0],estimate,project).id; level=0; view.showContract(id); if(estimate.isEmpty()) work(); else Md.toast(view,"Made from the estimate, which stays as it is"); };
        }
        view.menu("Type of agreement",names,actions);
    }

    /** False if none is open. */
    boolean show() {
        Contract contract=open==null?null:store.contract(open);
        if(contract==null) { open=null; return false; }
        if(level>=contract.levels()) level=0;
        List<String> changes=store.changes(contract); List<Contract> versions=store.versions(contract.family);
        LinearLayout header=view.heading(contract.title(),about(contract)+(changes==null || changes.isEmpty()?"":"  ·  changes "+String.join(", ",changes).toLowerCase(java.util.Locale.ROOT)),()->{ level=0; view.refresh(); });
        LinearLayout strip=view.strip();
        if(versions.size()>1) strip.addView(view.action("v"+contract.version+" of "+versions.get(0).version,Md.PRIMARY,()->{
            String[] names=new String[versions.size()]; Runnable[] actions=new Runnable[names.length];
            for(int i=0;i<names.length;i++) { Contract one=versions.get(i); names[i]="Version "+one.version+"  ·  "+Cobit.status(one.status)[1]; actions[i]=()->{ open=one.id; view.refresh(); }; }
            view.menu("Versions",names,actions);
        }),new LayoutParams(-2,view.dp(Md.TOUCH)));
        if(contract.office()) strip.addView(view.action("New bill",Md.PRIMARY,()->view.officeBill(contract)),new LayoutParams(-2,view.dp(Md.TOUCH)));
        else { if(contract.staged()) strip.addView(view.action("New bill",Md.PRIMARY,()->view.stageBill(contract)),new LayoutParams(-2,view.dp(Md.TOUCH))); strip.addView(view.action("New version",Md.PRIMARY,()->next(contract)),new LayoutParams(-2,view.dp(Md.TOUCH))); } strip.addView(new View(view.activity),new LayoutParams(0,1,1));
        view.stamp(strip,contract.status,()->{ if(contract.office()) Md.toast(view,THERE); else view.status(to->store.setContractStatus(contract.id,to)); });
        header.addView(view.icon("ic_share","Share PDF",Md.PRIMARY,()->{ Contract now=store.contract(contract.id); if(now!=null) view.send(BillPdf.fileName(now),BillPdf.of(now,store)); }),new LayoutParams(view.dp(Md.TOUCH),view.dp(Md.TOUCH)));
        header.addView(view.icon("ic_more","More",Md.ON_SURFACE_VARIANT,()->view.menu(contract.title(),new String[]{"Edit client","Edit work",view.projects().name(contract.project).isEmpty()?"Put in a project":"Project: "+view.projects().name(contract.project),"Make a material list","Send rate list to the site","Delete this version"},()->locked(contract,this::client),()->locked(contract,this::work),()->project(contract),()->view.materials().make(contract,""),()->rateList(contract.id),
            ()->Popup.confirm(view.activity,"Delete "+contract.label()+"?",contract.office()?"COBIT on the PC keeps it. Without any version here, it is not kept up to date any more.":"Other versions stay. It cannot be brought back.","Keep","Delete",()->{ open=null; store.deleteContract(contract.id); }))),new LayoutParams(view.dp(Md.TOUCH),view.dp(Md.TOUCH)));

        String[] names=new String[contract.levels()]; for(int i=0;i<names.length;i++) names[i]=Contract.LEVELS[i];
        view.addView(Popup.tabs(view.activity,names,level,at->{ level=at; view.refresh(); }),new LayoutParams(-1,view.dp(Md.TOUCH)));
        LinearLayout levels=view.strip();
        if(!contract.locked()) {
            if(level==0) { boolean on=view.editing(); if(on) levels.addView(view.action("Choose client",Md.PRIMARY,this::pick),new LayoutParams(-2,-1)); levels.addView(view.action(on?"Done":"Edit",Md.PRIMARY,()->view.editing(!on)),new LayoutParams(-2,-1)); }
            if(level==1) { levels.addView(view.action("Discount",Md.PRIMARY,()->{ Contract now=store.contract(open); if(now==null) return; Cobit.Total total=now.total();
                DiscountEditor.show(view.activity,total==null?BigDecimal.ZERO:total.gross,now.discount,typed->edit(c->c.discount=Cobit.percent(typed))); }),new LayoutParams(-2,-1)); levels.addView(view.action("Take rates",Md.PRIMARY,this::take),new LayoutParams(-2,-1)); levels.addView(view.action("Add item",Md.PRIMARY,()->line(contract.lines.size()+1,null)),new LayoutParams(-2,-1)); }
            if(level==2) levels.addView(view.action("Add material",Md.PRIMARY,()->material(null)),new LayoutParams(-2,-1));
            if(level==3) levels.addView(view.action("Add clause",Md.PRIMARY,()->clause(contract.clauses.size()+1,null)),new LayoutParams(-2,-1));
            if(level==4) { if(contract.stages.isEmpty()) levels.addView(view.action("Use the usual stages",Md.PRIMARY,()->edit(c->{ if(c.stages.isEmpty()) c.stages.addAll(Stage.usual(CobitStore::id)); })),new LayoutParams(-2,-1)); levels.addView(view.action("Add stage",Md.PRIMARY,()->stage(null)),new LayoutParams(-2,-1)); }
        } else { TextView note=view.label(contract.office()?"From COBIT on the PC, where it is changed.":"Finalised. Make a new version to change it.",Type.CAPTION,Md.SUCCESS,500); note.setPadding(view.dp(4),0,0,0); CobitView.most(note,2); levels.addView(note,new LayoutParams(0,-1,1)); levels.addView(view.action("Send rate list",Md.PRIMARY,()->rateList(contract.id)),new LayoutParams(-2,-1)); }
        LinearLayout body=view.column();
        if(level==0) parties(body,contract); if(level==1) lines(body,contract); if(level==2) materials(body,contract); if(level==3) clauses(body,contract); if(level==4) stages(body,contract);
        if(level!=1 && level!=4) view.addPage(view.surface(body));
        return true;
    }

    /** For the engineer, who measures by it and sends it back with the measurements. */
    private void rateList(String id) {
        Contract contract=store.contract(id); if(contract==null) return;
        try { SiteFile file=SiteBill.rates(contract,store.profile().get("name"),System.currentTimeMillis()); view.send(file,contract); }
        catch(IllegalArgumentException no) { Popup.show(view.activity,"Not ready to send",Popup.text(view.activity,no.getMessage(),Type.TITLE,Md.ON_SURFACE),600,Popup.close("Close")); }
    }

    /** Files it under another project, with its other versions. */
    private void project(Contract contract) { view.projects().choose("Project of this agreement",contract.project,new String[]{contract.get("work"),contract.get("client"),contract.get("site")},to->store.fileContract(contract.id,to)); }
    private void next(Contract contract) {
        Contract next=store.nextVersion(contract.id); if(next==null) return;
        open=next.id; view.refresh(); Md.toast(view,next.label()+" made. "+contract.label()+" stays as it is.");
    }
    private void locked(Contract contract,Runnable go) { if(contract.locked()) Md.toast(view,contract.office()?THERE:"It is finalised. Make a new version to change it."); else go.run(); }
    private void edit(Consumer<Contract> change) { try { store.editContract(open,change); } catch(Cobit.Finalised locked) { Md.toast(view,locked.getMessage()); } }

    // Level 1: the client and the work

    private void parties(LinearLayout body,Contract contract) {
        boolean on=view.editing() && !contract.locked(); view.field(body,"Project",view.projects().name(contract.project),on?()->project(contract):null);
        for(int i=0;i<Contract.FIELDS.length;i++) {
            String value=contract.get(Contract.FIELDS[i][0]); Runnable change=i<3?this::client:this::work;
            view.field(body,Contract.FIELDS[i][1],value,on?change:null);
        }
        view.field(body,"Date",BillPdf.day(contract.date),on?this::date:null);
        view.field(body,"Our code",contract.code,()->Md.toast(view,"The site engineer enters this code with the measurements"));
        if(!contract.from.isEmpty()) view.field(body,"Made from",contract.from,null);
    }
    private void pick() { view.clients().choose(client->edit(c->c.fields.put("client",client.get("name")))); }
    private void client() { fields("Client",0,3,null); }
    private void work() { fields("Work",3,Contract.FIELDS.length,this::date); }
    private void fields(String title,int from,int to,Runnable then) {
        Contract contract=store.contract(open); if(contract==null) return;
        String[] names=new String[to-from],values=new String[to-from]; for(int i=from;i<to;i++) { names[i-from]=Contract.FIELDS[i][1]; values[i-from]=contract.get(Contract.FIELDS[i][0]); }
        FormEditor.show(view.activity,title,names,values,typed->{ edit(c->{ for(int i=from;i<to;i++) c.fields.put(Contract.FIELDS[i][0],typed[i-from]); }); if(then!=null) then.run(); });
    }
    private void date() {
        Contract contract=store.contract(open); if(contract==null) return;
        java.time.LocalDate day; try { day=java.time.LocalDate.parse(contract.date); } catch(RuntimeException none) { day=java.time.LocalDate.now(); }
        DateTimePopup.date(view.activity,day,picked->edit(c->c.date=picked.toString()));
    }

    // Level 2: the rates

    private void lines(LinearLayout body,Contract contract) {
        Table table=view.abstracts(); body.addView(table,new LayoutParams(-1,-2));
        if(contract.lines.isEmpty()) table.none("No rates yet. Take them from a rate list, or add an item.");
        for(int i=0;i<contract.lines.size();i++) {
            Contract.Line line=contract.lines.get(i); int number=i+1; BigDecimal amount=line.amount();
            table.row(line.item.rate==null?Md.ERROR:Md.ON_SURFACE,()->locked(contract,()->line(number,line)),String.valueOf(number),line.item.name,(line.quantity==null?"per":Cobit.figure(line.quantity,Cobit.unit(line.item)))+"\n"+line.item.unit,line.item.rate==null?"not set":Cobit.money(line.item.rate),amount==null?"":Cobit.money(amount));
        }
        view.addView(view.scroll(body),new LayoutParams(-1,0,1));
        Cobit.Total total=contract.total();
        if(total!=null) view.foot("Value of these quantities",contract.value(),"GST and other taxes are not included",false,contract.discount==null?"":"₹ "+Cobit.money(total.gross)+" less "+Cobit.percent(contract.discount)+"%",null);
        else { TextView note=view.label("GST and other taxes are not included",Type.CAPTION,Md.ON_SURFACE_VARIANT,400); note.setPadding(view.dp(Md.INSET),view.dp(8),0,view.dp(8)); note.setBackground(Md.shape(view.activity,Md.CONTAINER)); view.dock(note); }
    }
    private void line(int number,Contract.Line line) {
        Cobit.Item item=line==null?new Cobit.Item(CobitStore.id()):line.item; BigDecimal[] quantity={null};
        ItemEditor.show(view.activity,number,line==null,item,line==null?null:line.quantity,new ItemEditor.Result() {
            @Override public void quantity(BigDecimal typed) { quantity[0]=typed; }
            @Override public void save(Cobit.Item saved,boolean another) {
                edit(c->{ Contract.Line now=c.line(saved.key); if(now==null) c.lines.add(new Contract.Line(saved,quantity[0])); else { now.item=saved; now.quantity=quantity[0]; } });
                if(another) line(line==null?number+1:store.contract(open).lines.size()+1,null);
            }
            @Override public void delete() { edit(c->c.lines.removeIf(one->one.item.key.equals(item.key))); }
        });
    }
    private void take() {
        LinearLayout body=view.column(); Dialog[] page={null}; List<Cobit.ItemList> lists=store.lists();
        if(lists.isEmpty()) view.none(body,"No rate lists yet. Make one under My rate lists first.");
        for(Cobit.ItemList one:lists) view.line(body,one.title(),"",CobitView.count(one),"",()->{ page[0].dismiss(); edit(c->c.take(one)); });
        page[0]=Popup.page(view.activity,"Take rates from",view.plainScroll(view.surface(body)),Popup.close("Close"));
    }

    // Level 3: the materials

    private void materials(LinearLayout body,Contract contract) {
        if(contract.materials.isEmpty()) view.none(body,"No materials");
        for(int i=0;i<contract.materials.size();i++) {
            Contract.Material one=contract.materials.get(i); if(i>0) body.addView(view.rule(),new LayoutParams(-1,view.dp(1)));
            LinearLayout row=view.item(String.valueOf(i+1),one.name,one.grade,"","",Md.PRIMARY,true); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(view.dp(Md.PAD),view.dp(8),view.dp(4),view.dp(8));
            view.pressed(row,()->locked(contract,()->material(one)));
            TextView by=view.action(one.by(),Md.PRIMARY,()->locked(contract,()->edit(c->{ for(Contract.Material now:c.materials) if(now.id.equals(one.id)) now.byClient=!now.byClient; }))); by.setContentDescription("Supplied by "+one.by()+". Change");
            row.addView(by,new LayoutParams(-2,view.dp(Md.TOUCH))); body.addView(row,new LayoutParams(-1,-2));
        }
    }
    private void material(Contract.Material one) {
        FormEditor.show(view.activity,one==null?"New material":"Edit material",new String[]{one==null?"Material":"Material, empty to remove it","Grade or specification"},one==null?new String[]{"",""}:new String[]{one.name,one.grade},typed->edit(c->{
            if(one==null) { if(!typed[0].isEmpty()) c.materials.add(new Contract.Material(CobitStore.id(),typed[0],typed[1],false)); return; }
            if(typed[0].isEmpty()) c.materials.removeIf(now->now.id.equals(one.id));
            for(Contract.Material now:c.materials) if(now.id.equals(one.id)) { now.name=typed[0]; now.grade=typed[1]; }
        }));
    }

    // Level 5: the payment schedule

    private void stages(LinearLayout body,Contract contract) {
        Table plan=new Table(view.activity,new float[]{.45f,4.2f,1.2f},"clr").head("Sl","Stage","Part"); body.addView(plan,new LayoutParams(-1,-2));
        if(contract.stages.isEmpty()) plan.none("No payment schedule. The work is paid as it is measured. Use the usual stages, or add your own.");
        for(int i=0;i<contract.stages.size();i++) { Stage one=contract.stages.get(i); int at=i; plan.row(Md.ON_SURFACE,()->locked(contract,()->stage(one,at)),String.valueOf(i+1),one.name,one.part()); }
        String off=Stage.off(contract.stages); if(!contract.stages.isEmpty()) plan.foot(null,off.isEmpty()?"The whole value":off,Stage.all(contract.stages).stripTrailingZeros().toPlainString()+"%",off.isEmpty()?Md.ON_SURFACE:Md.ERROR);
        // What that comes to for each item, such as a floor.
        int open=0; if(contract.staged()) for(Contract.Line line:contract.lines) {
            BigDecimal worth=contract.worth(line); if(worth==null) { open++; continue; } Table table=new Table(view.activity,new float[]{3.2f,1,1.8f},"lrr"); table.title(line.item.name,""); List<BigDecimal> due=Stage.split(worth,contract.stages);
            for(int i=0;i<due.size();i++) table.row(Md.ON_SURFACE,null,contract.stages.get(i).name,contract.stages.get(i).part(),Cobit.money(due.get(i)));
            table.foot(null,"Value","₹ "+Cobit.money(worth),Md.ON_SURFACE); LayoutParams room=new LayoutParams(-1,-2); room.setMargins(0,view.dp(Md.GAP),0,0); body.addView(table,room);
        }
        view.addView(view.scroll(body),new LayoutParams(-1,0,1));
        view.foot("Value of these quantities",contract.value().isEmpty()?"Not known":contract.value(),(open==0?"":open==1?"1 item has no quantity or rate yet. ":open+" items have no quantity or rate yet. ")+"GST and other taxes are not included",false,contract.discount==null?"":"less "+Cobit.percent(contract.discount)+"%",null);
    }
    private void stage(Stage one,int at) {
        String id=one.id; List<String> names=new java.util.ArrayList<>(); List<Runnable> actions=new java.util.ArrayList<>(); names.add("Edit"); actions.add(()->stage(one));
        if(at>0) { names.add("Move up"); actions.add(()->edit(c->{ Stage now=Stage.of(c.stages,id); int from=c.stages.indexOf(now); if(from>0) { c.stages.remove(from); c.stages.add(from-1,now); } })); }
        names.add("Delete"); actions.add(()->edit(c->c.stages.removeIf(now->now.id.equals(id)))); view.menu(one.name,names.toArray(new String[0]),actions.toArray(new Runnable[0]));
    }
    private void stage(Stage one) {
        FormEditor.show(view.activity,one==null?"New stage":"Edit stage",new String[]{"Stage","Part of the value, in percent"},one==null?new String[]{"",""}:new String[]{one.name,one.percent.stripTrailingZeros().toPlainString()},typed->{
            if(typed[0].isEmpty() && typed[1].isEmpty()) return; if(typed[0].isEmpty()) { Md.toast(view,"A stage needs a name"); return; }
            BigDecimal percent; try { percent=Stage.percent(typed[1]); } catch(IllegalArgumentException no) { Md.toast(view,no.getMessage()); return; }
            edit(c->{ Stage now=one==null?null:Stage.of(c.stages,one.id); if(now==null) c.stages.add(new Stage(CobitStore.id(),typed[0],percent)); else { now.name=typed[0]; now.percent=percent; } });
        });
    }

    // Level 4: the terms

    private void clauses(LinearLayout body,Contract contract) {
        if(contract.clauses.isEmpty()) view.none(body,"No terms");
        for(int i=0;i<contract.clauses.size();i++) { Contract.Clause one=contract.clauses.get(i); int number=i+1; view.line(body,number+".  "+one.title,one.text,"","",()->locked(contract,()->clause(number,one))); }
    }
    private void clause(int number,Contract.Clause one) {
        FormEditor.show(view.activity,"Clause "+number,new String[]{one==null?"Heading":"Heading, empty to remove it","Text"},one==null?new String[]{"",""}:new String[]{one.title,one.text},true,null,null,typed->edit(c->{
            boolean empty=typed[0].isEmpty() && typed[1].isEmpty();
            if(one==null) { if(!empty) c.clauses.add(new Contract.Clause(CobitStore.id(),typed[0],typed[1])); return; }
            if(empty) c.clauses.removeIf(now->now.id.equals(one.id));
            for(Contract.Clause now:c.clauses) if(now.id.equals(one.id)) { now.title=typed[0]; now.text=typed[1]; }
        }));
    }
}
