
package local.dashboard;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Payment schedules, and the running bills that follow them. The figures are those of a made-up house of five floors at 1,200 per sq ft. */
public final class StageTest {
    private static int made,checks;
    private static String id() { return "id"+(++made); }
    private static void is(Object want,Object got) { checks++; if(!String.valueOf(want).equals(String.valueOf(got))) throw new AssertionError("expected "+want+" but got "+got); }
    private static void refused(Runnable task) { checks++; try { task.run(); } catch(IllegalArgumentException expected) { return; } throw new AssertionError("Was accepted"); }

    private static final String[][] FLOORS={{"Basement","4000"},{"Ground floor","4100"},{"First floor","4200"},{"Second floor","4200"},{"Third floor","4300"}};
    /** A schedule of its own, whatever new contracts start with. */
    private static final String[][] PLAN={{"Advance, on signing","10"},{"Foundation, up to plinth slab","30"},{"Completion of slab","30"},{"Internal plaster","15"},{"External plaster","10"},{"Retention, after the defects liability period","5"}};
    private static Contract contract() {
        Contract one=new Contract("c1","family",1,1); one.type="unit"; one.template(StageTest::id); one.stages.clear(); for(String[] stage:PLAN) one.stages.add(new Stage(id(),stage[0],new BigDecimal(stage[1]))); one.fields.put("number","1"); one.fields.put("work","House"); one.fields.put("client","Client");
        for(String[] floor:FLOORS) { Cobit.Item item=new Cobit.Item(floor[0]); item.name=floor[0]; item.unit="sq ft"; item.rate=Cobit.rate("1200"); one.lines.add(new Contract.Line(item,new BigDecimal(floor[1]))); }
        return one;
    }
    private static Cobit.Book bill(Contract of,String number,String date,List<Cobit.Book> all) {
        Cobit.Book one=new Cobit.Book("b"+number,Long.parseLong(number)); one.number=number; one.date=date; one.imperial=true; one.work=of.get("work"); one.client=of.get("client"); one.discount=of.discount; Cobit.follow(one,of); all.add(one); Cobit.subtract(one,all); return one;
    }
    private static String stage(Contract of,int at) { return of.stages.get(at).id; }
    private static void tick(Cobit.Book bill,Contract of,String floor,int... stages) { for(int at:stages) Cobit.claim(bill,floor,stage(of,at),true); }
    private static String total(Cobit.Book bill) { return Cobit.money(Cobit.total(bill).amount); }
    private static void finish(Cobit.Book bill,List<Cobit.Book> all) { Cobit.subtract(bill,all); bill.status="final"; }
    private static void measure(Cobit.Book bill,String floor,String length,String breadth) { bill.entry(floor).rows.clear(); bill.entry(floor).rows.add(new Cobit.Row(id(),Cobit.typed(null,true,new String[]{"Slab","",length,breadth,""}))); }
    private static String claims(Cobit.Entry entry) { List<String> all=new ArrayList<>(); BigDecimal sum=BigDecimal.ZERO; for(Cobit.Claim one:Cobit.claims(entry)) { all.add((one.stage==null?"settled":one.stage.part())+one.change+" "+Cobit.money(one.amount)); if(!one.change.equals(Mark.GONE)) sum=sum.add(one.amount); } is(Cobit.money(Cobit.sum(entry).amount),Cobit.money(sum)); return String.join(", ",all); }

    private static void schedule() {
        Contract deal=contract(); is(true,deal.staged()); is(5,deal.levels()); is(6,deal.stages.size()); is("",Stage.off(deal.stages)); is(20,deal.clauses.size()); is("2,49,60,000.00",deal.value().substring(2));
        is("[480000.00, 1440000.00, 1440000.00, 720000.00, 480000.00, 240000.00]",Stage.split(deal.worth(deal.lines.get(0)),deal.stages)); is("[492000.00, 1476000.00, 1476000.00, 738000.00, 492000.00, 246000.00]",Stage.split(deal.worth(deal.lines.get(1)),deal.stages));
        BigDecimal advance=BigDecimal.ZERO; for(Contract.Line line:deal.lines) advance=advance.add(Stage.split(deal.worth(line),deal.stages).get(0)); is("24,96,000.00",Cobit.money(advance));
        // Whole stages make up the whole value, whatever it is.
        for(String value:new String[]{"0.01","99.99","1000.07","4800000.33"}) { BigDecimal all=BigDecimal.ZERO; for(BigDecimal one:Stage.split(new BigDecimal(value),deal.stages)) all=all.add(one); is(value,all); }
        for(Contract.Clause one:deal.clauses) if(one.title.equals("Mobilisation advance") || one.title.equals("Retention money")) is(false,one.text.contains("10%") || one.text.contains("keeps back"));
        // The schedule belongs to the version.
        Contract next=new Contract("c2","family",2,2); next.take(deal); is("[]",next.changes(deal)); next.stages.get(1).percent=Stage.percent("25%"); is("[Payment]",next.changes(deal)); is("30%",deal.stages.get(1).part()); is("The stages add up to 95%, not 100%.",Stage.off(next.stages));
        deal.status="final"; is("c1",Contract.standing(Arrays.asList(next,deal)).id); next.status="final"; is("c2",Contract.standing(Arrays.asList(next,deal)).id);
        for(String type:new String[]{"civil","labour","item","material"}) { Contract other=new Contract("x","x",1,1); other.type=type; other.template(StageTest::id); is("4 false 0",other.levels()+" "+other.staged()+" "+other.stages.size()); }
        for(String bad:new String[]{"","0","101","-5","7.555","ten"}) refused(()->Stage.percent(bad)); is("7.5%",new Stage("s","",Stage.percent(" 7.50 % ")).part());
    }

    private static void bills() {
        Contract deal=contract(); List<Cobit.Book> all=new ArrayList<>(); Cobit.Book first=bill(deal,"1","2026-07-16",all); is("0.00 0",total(first)+" "+Cobit.total(first).open); is(false,Cobit.shown(first.entries.get(0)));
        for(String[] floor:FLOORS) tick(first,deal,floor[0],0); is("24,96,000.00",total(first)); finish(first,all);
        Cobit.Book second=bill(deal,"2","2026-08-20",all); is("0.00",total(second)); is("[RA Bill 1 of 16 Jul 2026]",second.earlier); tick(second,deal,"Basement",1); is("14,40,000.00",total(second)); is("30% 14,40,000.00",claims(second.entry("Basement"))); is("Due to date ₹ 19,20,000.00, less billed before ₹ 4,80,000.00",Cobit.lessBefore(second.entry("Basement")));
        // The advance is in the first bill.
        refused(()->tick(second,deal,"Basement",0)); finish(second,all);
        // Measured: 4,100 sq ft and not 4,000. A running bill goes by the agreement all the same, and keeps the measurement for the final one.
        Cobit.Book third=bill(deal,"3","2026-09-10",all); measure(third,"Basement","100'","41'"); Cobit.subtract(third,all); tick(third,deal,"Basement",2); is("4000.00 4100.00",Cobit.sum(third.entry("Basement")).quantity+" "+Cobit.sum(third.entry("Basement")).measured); is("by the agreement, measured 4,100.00 for the final bill",Cobit.basis(third.entry("Basement"))); is("30% 14,40,000.00",claims(third.entry("Basement"))); finish(third,all);
        // Measuring alone bills nothing.
        Cobit.Book fourth=bill(deal,"4","2026-10-10",all); is("0.00",total(fourth)); measure(fourth,"First floor","10'","10'"); Cobit.subtract(fourth,all); is("0.00",total(fourth)); fourth.entry("First floor").rows.clear();
        // The final bill goes by the measured quantity, so that all the stages make up the whole of it.
        is(false,Cobit.closed("family",all)); fourth.kind="final"; Cobit.subtract(fourth,all); is(true,Cobit.closed("family",all)); is("4100.00",Cobit.sum(fourth.entry("Basement")).quantity); is("measured",Cobit.basis(fourth.entry("Basement"))); is("by the agreement, not measured yet",Cobit.basis(fourth.entry("Ground floor")));
        is("settled 84,000.00",claims(fourth.entry("Basement"))); tick(fourth,deal,"Basement",3,4,5); is("15,60,000.00",Cobit.money(Cobit.sum(fourth.entry("Basement")).amount)); finish(fourth,all);
        BigDecimal paid=BigDecimal.ZERO; for(Cobit.Book one:all) if(one.entry("Basement")!=null) paid=paid.add(Cobit.sum(one.entry("Basement")).amount); is("49,20,000.00",Cobit.money(paid));
        // Finalised bills stay as they are; only drafts are worked out anew.
        is("14,40,000.00",total(second)); is("14,40,000.00",total(third));
        // A draft has a stage too: it cannot be in two bills, and what a draft bills is not subtracted.
        Cobit.Book fifth=bill(deal,"5","2026-11-01",all); tick(fifth,deal,"Ground floor",1); Cobit.Book sixth=bill(deal,"6","2026-11-02",all); refused(()->tick(sixth,deal,"Ground floor",1)); is("[RA Bill 5 of 1 Nov 2026]",sixth.waiting); is("RA Bill 5",sixth.entry("Ground floor").taken.get(stage(deal,1)));
        Cobit.claim(fifth,"Ground floor",stage(deal,1),false); Cobit.subtract(sixth,all); tick(sixth,deal,"Ground floor",1); is("14,76,000.00",total(sixth));
        // Measured work of the same name for the same client is apart from the schedule.
        Cobit.Book other=new Cobit.Book("m",99); other.number="7"; other.date="2026-12-01"; other.work="House"; other.client="Client"; other.net=true; all.add(other); Cobit.subtract(other,all); is("[]",other.earlier);
        refused(()->Cobit.remove(sixth,"Basement")); Project.Sum sum=new Project.Sum(); is("0",sum.billed);
    }

    private static String phases(Cobit.Book bill) { List<String> all=new ArrayList<>(); for(Cobit.Phase one:Cobit.phases(bill)) all.add(one.stage.part()+" x"+one.open.size()+(one.blank>0?" -"+one.blank:"")+" "+Cobit.money(one.all)); return String.join(", ",all); }
    /** A stage is chosen, and the bill is made for it. */
    private static void phases() {
        Contract deal=contract(); List<Cobit.Book> all=new ArrayList<>(); Cobit.Book first=bill(deal,"1","2026-07-16",all); is("10% x5 24,96,000.00, 30% x5 74,88,000.00, 30% x5 74,88,000.00, 15% x5 37,44,000.00, 10% x5 24,96,000.00, 5% x5 12,48,000.00",phases(first));
        // Looking bills nothing. What was shown is what the bill comes to.
        is("0.00",total(first)); for(Cobit.Entry entry:first.entries) is("[]",entry.due); Cobit.complete(first,stage(deal,0),null); is("24,96,000.00",total(first)); finish(first,all);
        Cobit.Book plinth=bill(deal,"2","2026-08-20",all); is("30% x5 74,88,000.00",phases(plinth).split(", (?=\\d+(\\.\\d)?% )")[0]); is("14,40,000.00",Cobit.money(Cobit.phases(plinth).get(0).each.get(0)));
        Cobit.complete(plinth,stage(deal,1),Arrays.asList("Basement")); is("14,40,000.00",total(plinth)); is("30% 14,40,000.00",claims(plinth.entry("Basement"))); is(false,Cobit.shown(plinth.entry("Ground floor"))); 
        // Another draft leaves out what this one has, and a stage billed for every item is not offered.
        Cobit.Book next=bill(deal,"3","2026-08-21",all); is(5,Cobit.phases(next).size()); is(4,Cobit.phases(next).get(0).open.size()); refused(()->Cobit.complete(next,stage(deal,1),Arrays.asList("Basement"))); refused(()->Cobit.complete(next,stage(deal,0),null)); refused(()->Cobit.complete(next,"other",null)); is("0.00",total(next));
        // Measured since: the amount stays that of the agreement.
        finish(plinth,all); Cobit.subtract(next,all); measure(next,"Basement","100'","41'"); Cobit.subtract(next,all); is("14,40,000.00",Cobit.money(Cobit.phases(next).get(1).each.get(0))); Cobit.complete(next,stage(deal,2),Arrays.asList("Basement")); is("14,40,000.00",total(next)); finish(next,all);
        // The final bill takes all that is left but the retention, and the difference; the retention after it goes by the measured quantity too.
        Cobit.Book end=bill(deal,"4","2027-01-01",all); end.kind="final"; Cobit.subtract(end,all); Cobit.finish(end); is(4,end.entry("Ground floor").due.size()); is(2,end.entry("Basement").due.size()); is(false,end.entry("Basement").due.contains(stage(deal,5))); is("13,14,000.00",Cobit.money(Cobit.sum(end.entry("Basement")).amount)); finish(end,all);
        Cobit.Book kept=bill(deal,"5","2027-12-01",all); is(1,Cobit.phases(kept).size()); is("2,46,000.00",Cobit.money(Cobit.phases(kept).get(0).each.get(0))); Cobit.claim(kept,"Basement",stage(deal,5),true); BigDecimal paid=BigDecimal.ZERO; for(Cobit.Book one:all) paid=paid.add(Cobit.sum(one.entry("Basement")).amount); is("49,20,000.00",Cobit.money(paid));
        // The advance is billed for all the floors at once, and taken back so.
        Contract fresh=contract(); Cobit.Book start=bill(fresh,"1","2026-07-16",new ArrayList<>()); Cobit.complete(start,stage(fresh,0),Arrays.asList("Basement")); is("24,96,000.00",total(start)); Cobit.claim(start,"First floor",stage(fresh,0),false); is("0.00",total(start)); Cobit.claim(start,"First floor",stage(fresh,0),true); is("24,96,000.00",total(start));
        // The same floor in a bill of measured work is pointed out, and nothing else is.
        Cobit.Book old=new Cobit.Book("old",1),apart=new Cobit.Book("apart",2); for(Cobit.Book one:Arrays.asList(old,apart)) { one.number="9"; one.date="2026-06-01"; Cobit.Entry floor=new Cobit.Entry(deal.lines.get(0).item.copy()); one.entries.add(floor); } measure(old,"Basement","10'","10'");
        is("",Cobit.twice(next,Arrays.asList(old,apart))); next.project=old.project=apart.project="p"; is("",Cobit.twice(next,Arrays.asList(apart))); is(Cobit.label(old),Cobit.twice(next,Arrays.asList(old,apart,plinth))); old.project="q"; is("",Cobit.twice(next,Arrays.asList(old)));
        // With a discount, all the items of a stage come to exactly what the bill does.
        Contract less=contract(); less.discount=new BigDecimal("2.5"); less.lines.get(0).quantity=new BigDecimal("1000.13"); less.lines.get(1).quantity=new BigDecimal("333.33"); Cobit.Book odd=bill(less,"1","2026-07-16",new ArrayList<>()); String shown=Cobit.money(Cobit.phases(odd).get(3).all); Cobit.complete(odd,stage(less,3),null); is(shown,total(odd));
        // An item without a quantity waits; with none that has one, there is nothing to bill.
        Contract open=contract(); open.lines.get(0).quantity=null; Cobit.Book part=bill(open,"1","2026-07-16",new ArrayList<>()); is(1,Cobit.phases(part).get(1).blank); Cobit.complete(part,stage(open,1),null); is(true,part.entry("Basement").due.isEmpty()); is(0,Cobit.total(part).open);
        for(Contract.Line line:open.lines) line.quantity=null; Cobit.Book none=bill(open,"1","2026-07-16",new ArrayList<>()); is(6,Cobit.phases(none).size()); refused(()->Cobit.complete(none,stage(open,1),null));
        is("[]",Cobit.phases(new Cobit.Book("m",1)));
    }
    /** What a new unit rate contract starts with. Its stage of completion waits for the final bill. */
    private static void usual() {
        Contract deal=contract(); deal.stages.clear(); deal.stages.addAll(Stage.usual(StageTest::id)); List<String> parts=new ArrayList<>(); for(Stage one:deal.stages) parts.add(one.part()); is("[10%, 25%, 35%, 10%, 7.5%, 5%, 2.5%, 5%]",parts); is("",Stage.off(deal.stages));
        for(int i=0;i<8;i++) is((i==0)+" "+(i==6)+" "+(i==7),deal.stages.get(i).advance()+" "+deal.stages.get(i).last()+" "+deal.stages.get(i).retention());
        List<Cobit.Book> all=new ArrayList<>(); Cobit.Book first=bill(deal,"1","2026-07-16",all); is(7,Cobit.phases(first).size()); refused(()->tick(first,deal,"Basement",6)); refused(()->Cobit.complete(first,stage(deal,6),null)); for(int i=0;i<6;i++) Cobit.complete(first,stage(deal,i),null); is("2,30,88,000.00",total(first)); finish(first,all);
        Cobit.Book end=bill(deal,"2","2027-01-01",all); is(1,Cobit.phases(end).size()); Cobit.turn(end,"final"); measure(end,"Basement","100'","41'"); Cobit.subtract(end,all); Cobit.finish(end); is("["+stage(deal,6)+"]",end.entry("Basement").due); is("2,34,000.00",Cobit.money(Cobit.sum(end.entry("Basement")).amount));
        // Turned back into a running bill it lets go of that stage.
        Cobit.turn(end,"running"); is("[]",end.entry("Basement").due); Cobit.turn(end,"final"); Cobit.subtract(end,all); finish(end,all);
        // Left out of the final bill, it can still be billed after it.
        Cobit.Book after=bill(deal,"3","2027-02-01",all); is(2,Cobit.phases(after).size()); tick(after,deal,"Basement",6); is("1,23,000.00",claims(after.entry("Basement")).replace("2.5% ",""));
    }
    private static String past(Cobit.Entry entry) { Cobit.Entry from=Cobit.carried(entry); if(from==null) return "none"; is(Cobit.sum(entry).quantity,Cobit.sum(from).measured); List<String> all=new ArrayList<>(); for(Cobit.Row row:from.rows) all.add(Cobit.sizes(from.item,row.cells,true,false)); return entry.in+": "+String.join(" + ",all); }
    /** A bill that goes by an earlier measurement has it to show. */
    private static void sheets() {
        Contract deal=contract(); List<Cobit.Book> all=new ArrayList<>(); Cobit.Book first=bill(deal,"1","2026-07-16",all); measure(first,"Basement","100'","41'"); first.entry("Basement").rows.add(new Cobit.Row(id(),Cobit.typed(null,true,new String[]{"Porch","2","10'","5'",""}))); tick(first,deal,"Basement",1); finish(first,all);
        // A running bill goes by the agreement, so it shows none.
        Cobit.Book second=bill(deal,"2","2026-08-20",all); is("none",past(second.entry("Basement"))); measure(second,"Ground floor","50'","80'"); tick(second,deal,"Ground floor",1); finish(second,all);
        Cobit.Book end=bill(deal,"3","2026-09-20",all); Cobit.turn(end,"final"); Cobit.subtract(end,all); Cobit.finish(end); String before=total(end); is("4200.00",Cobit.sum(end.entry("Basement")).quantity);
        String base=past(end.entry("Basement")); is(true,base.startsWith("RA Bill 1 of 16 Jul 2026: ") && base.contains(" + 2 × ")); is(true,past(end.entry("Ground floor")).startsWith("RA Bill 2 of 20 Aug 2026: ")); is("none",past(end.entry("First floor"))); 
        is(2,end.entry("Basement").from.rows.size()); is(true,end.entry("Basement").rows.isEmpty());
        // Measured again in a later bill, only that counts; so it does in the final bill itself.
        Cobit.Book again=bill(deal,"4","2026-09-01",all); measure(again,"Basement","100'","42'"); finish(again,all); Cobit.subtract(end,all); is(before,total(end)); is(true,past(end.entry("Basement")).startsWith("RA Bill 4 of 1 Sep 2026: ")); is(1,end.entry("Basement").from.rows.size());
        measure(end,"Ground floor","50'","82'"); Cobit.subtract(end,all); is("none",past(end.entry("Ground floor"))); is("4100.00",Cobit.sum(end.entry("Ground floor")).quantity);
        // Turned back into a running bill it goes by the agreement again.
        Cobit.turn(end,"running"); Cobit.subtract(end,all); is("none",past(end.entry("Basement"))); Cobit.turn(end,"final"); finish(end,all);
        // The retention goes by the measured area too, whichever bill that was measured in.
        Cobit.Book last=bill(deal,"5","2027-09-01",all); Cobit.complete(last,stage(deal,5),null); is(true,past(last.entry("Basement")).startsWith("RA Bill 4 of 1 Sep 2026: ")); is(true,past(last.entry("Ground floor")).startsWith("Final Bill 3 of 20 Sep 2026: "));
        // What was finalised before these were kept has none, and its quantity stands.
        last.entry("Basement").from=null; is("4200.00",Cobit.sum(last.entry("Basement")).quantity); is(null,Cobit.carried(last.entry("Basement")));
        // A measurement taken out in a correction copy is not carried.
        Cobit.Book copy=new Cobit.Book("c1",99); Cobit.correct(first,copy,1); all.add(copy); Cobit.unmeasure(copy,copy.entry("Basement"),copy.entry("Basement").rows.get(1).id); finish(copy,all); all.remove(again); Cobit.Book check=bill(deal,"6","2026-08-01",all); check.entry("Basement").estimate=false; is("4100.00",Cobit.sum(check.entry("Basement")).quantity); is(1,Cobit.carried(check.entry("Basement")).rows.size());
    }
    private static Cobit.Book correct(Cobit.Book from,String id,int count,List<Cobit.Book> all) { Cobit.Book copy=new Cobit.Book(id,1000+count); Cobit.correct(from,copy,count); copy.imperial=true; all.add(copy); Cobit.subtract(copy,all); return copy; }
    private static void resize(Cobit.Book copy,String floor,String length,String breadth) { Cobit.Entry entry=copy.entry(floor); entry.rows.get(0).cells=Cobit.typed(null,true,new String[]{"Slab","",length,breadth,""}); entry.rows.get(0).mark.change=Mark.CHANGED; entry.rows.get(0).mark.was=Cobit.typed(null,true,new String[]{"Slab","","1'","1'",""}); }
    private static String area(Cobit.Book bill,List<Cobit.Book> all,String floor) { Cobit.subtract(bill,all); Cobit.Sum sum=Cobit.sum(bill.entry(floor)); return sum.quantity+" "+past(bill.entry(floor)).replaceFirst(": .*",""); }
    /** A measurement corrected after a later bill was finalised: that bill copied the old area, which no longer counts. */
    private static void corrected() {
        Contract deal=contract(); String[] parts={"10","30","30","15","10","5"}; for(int i=0;i<6;i++) deal.stages.get(i).percent=new BigDecimal(parts[i]); List<Cobit.Book> all=new ArrayList<>(); Cobit.Book first=bill(deal,"1","2026-07-16",all); measure(first,"Basement","100'","42'"); tick(first,deal,"Basement",1); finish(first,all);
        Cobit.Book second=bill(deal,"2","2026-08-20",all); tick(second,deal,"Basement",2); finish(second,all); is("4200.00",second.entry("Basement").last);
        Cobit.Book end=bill(deal,"9","2026-12-01",all); Cobit.turn(end,"final"); is("4200.00 RA Bill 1 of 16 Jul 2026",area(end,all,"Basement")); Cobit.finish(end);
        // A draft of a correction copy changes nothing yet.
        Cobit.Book copy=correct(first,"c1",1,all); resize(copy,"Basement","100'","41'"); is("4200.00 RA Bill 1 of 16 Jul 2026",area(end,all,"Basement"));
        finish(copy,all); is("4100.00 RA Bill 1-C1 of 16 Jul 2026",area(end,all,"Basement")); is(1,Cobit.carried(end.entry("Basement")).rows.size());
        // 95% of 49,20,000, less the 60% of 48,00,000 that was billed.
        is("17,94,000.00",Cobit.money(Cobit.sum(end.entry("Basement")).amount)); is("4200.00 14,40,000.00",second.entry("Basement").last+" "+total(second));
        // The latest of several correction copies counts.
        Cobit.Book more=correct(first,"c2",2,all); resize(more,"Basement","100'","40'"); finish(more,all); is("4000.00 RA Bill 1-C2 of 16 Jul 2026",area(end,all,"Basement")); all.remove(more); is("4100.00 RA Bill 1-C1 of 16 Jul 2026",area(end,all,"Basement"));
        // What a later bill measured itself still wins.
        Cobit.Book third=bill(deal,"3","2026-09-20",all); measure(third,"Basement","100'","43'"); finish(third,all); is("4300.00 RA Bill 3 of 20 Sep 2026",area(end,all,"Basement")); all.remove(third);
        // All of it taken out: the item goes by the agreement again, not by the copied area.
        Cobit.Book none=correct(first,"c3",3,all); Cobit.unmeasure(none,none.entry("Basement"),none.entry("Basement").rows.get(0).id); finish(none,all); is("4000.00 none",area(end,all,"Basement")); is("by the agreement, not measured yet",Cobit.basis(end.entry("Basement"))); all.remove(none);
        // The bill that measured it is gone, or is dated later now: the copied area is all there is, with its measurements.
        all.remove(first); all.remove(copy); is("4200.00 RA Bill 1 of 16 Jul 2026",area(end,all,"Basement")); all.add(first); first.date="2027-01-01"; is("4200.00 RA Bill 1 of 16 Jul 2026",area(end,all,"Basement")); first.date="2026-07-16";
        // Its area stands beside an older measurement too, as it was the later one.
        Cobit.Book early=bill(deal,"0","2026-07-01",all); measure(early,"Basement","100'","39'"); finish(early,all); all.remove(first); is("4200.00 RA Bill 1 of 16 Jul 2026",area(end,all,"Basement")); all.remove(early);
        // A bill set back to draft, measured otherwise and finalised again counts as it is now.
        all.add(first); String[] kept=first.entry("Basement").rows.get(0).cells; measure(first,"Basement","100'","40'6\""); is("4050.00 RA Bill 1 of 16 Jul 2026",area(end,all,"Basement")); first.entry("Basement").rows.get(0).cells=kept;
        // Finalised before the measurements were kept: the area as it was measured counts where there is one, else the copied one.
        second.entry("Basement").from=null; second.entry("Basement").in=""; all.add(copy); is("4100.00 RA Bill 1-C1 of 16 Jul 2026",area(end,all,"Basement")); all.remove(copy); all.remove(first); is("4200.00 none",area(end,all,"Basement"));
        // The final bill was finalised before the correction: it stays, and the retention settles the difference.
        all.add(first); Cobit.subtract(end,all); end.status="final"; String stood=total(end); is("4200.00",Cobit.sum(end.entry("Basement")).quantity); all.add(copy); is(stood,total(end));
        Cobit.Book last=bill(deal,"10","2027-12-01",all); Cobit.complete(last,stage(deal,5),Arrays.asList("Basement")); is("4100.00 RA Bill 1-C1 of 16 Jul 2026",area(last,all,"Basement")); is("5% 2,46,000.00, settled −1,14,000.00",claims(last.entry("Basement")));
    }
    private static void changes() {
        // A discount goes off the whole bill, and extra work stands beside the stages.
        Contract deal=contract(); deal.discount=new BigDecimal("2"); List<Cobit.Book> all=new ArrayList<>(); Cobit.Book first=bill(deal,"1","2026-07-16",all); tick(first,deal,"Basement",2); is("14,11,200.00",total(first)); is("4704000.00",deal.worth(deal.lines.get(0)));
        Cobit.Item extra=new Cobit.Item("extra"); extra.name="Chajja"; extra.unit="Nos"; extra.rate=Cobit.rate("1000"); Cobit.Entry work=new Cobit.Entry(extra); work.rows.add(new Cobit.Row("r",new String[]{"","5","","",""})); first.entries.add(work); is("14,16,100.00",total(first));
        // New rates of other work leave the agreement alone.
        Cobit.ItemList list=new Cobit.ItemList("l","l",1,1); Cobit.Item cheap=new Cobit.Item("Basement"); cheap.unit="sq ft"; cheap.rate=Cobit.rate("1"); list.items.add(cheap); Cobit.apply(first,list); is("1200.00",first.entry("Basement").item.rate); finish(first,all);
        // A new version of the agreement: another rate and a larger floor. What was ticked and measured stays, and the difference is settled.
        Cobit.Book second=bill(deal,"2","2026-08-01",all); tick(second,deal,"Basement",1); Contract next=new Contract("c2","family",2,2); next.take(deal); next.discount=null; next.lines.get(0).item.rate=Cobit.rate("1300"); next.fields.put("number","1");
        Cobit.follow(second,next); second.discount=null; Cobit.subtract(second,all); is("Agreement 1 v2",second.agreement); is("30% 15,60,000.00, settled 1,20,000.00",claims(second.entry("Basement")));
        // A correction copy takes the place of its original, and shows what was changed in it.
        finish(second,all); Cobit.Book copy=new Cobit.Book("copy",50); Cobit.correct(second,copy,1); copy.imperial=true; all.add(copy); Cobit.subtract(copy,all); is(total(second),total(copy)); is(0,Cobit.changed(copy)); tick(copy,next,"First floor",3); Cobit.claim(copy,"Basement",stage(next,1),false); Cobit.subtract(copy,all); is(2,Cobit.changed(copy)); is("15%added 7,56,000.00",claims(copy.entry("First floor")));
        is(true,Cobit.shown(copy.entry("Basement"))); is("30%removed 15,60,000.00",claims(copy.entry("Basement"))); finish(copy,all);
        // The stage that was taken out can be billed again, and the one that was added cannot.
        Cobit.Book third=bill(next,"3","2026-09-01",all); refused(()->tick(third,next,"First floor",3)); tick(third,next,"Basement",1); is("16,80,000.00",total(third));
        // No quantity: nothing can be billed until it is measured.
        Contract open=contract(); open.lines.get(0).quantity=null; List<Cobit.Book> apart=new ArrayList<>(); Cobit.Book bill=bill(open,"1","2026-07-16",apart); is(0,Cobit.total(bill).open); tick(bill,open,"Basement",4); is(1,Cobit.total(bill).open); measure(bill,"Basement","10'","10'"); is("12,000.00",total(bill)); is(null,open.worth(open.lines.get(0)));
    }

    public static void main(String[] args) { schedule(); bills(); phases(); usual(); sheets(); corrected(); changes(); System.out.println("StageTest: "+checks+" checks passed"); }
}
