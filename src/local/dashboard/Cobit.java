package local.dashboard;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What a bill is made of and how it adds up. Amounts never include GST or any other tax. */
final class Cobit {
    private static final MathContext MATH=MathContext.DECIMAL128;

    /** A unit of measure: how many dimensions it takes, its size in metres, and the decimals it is billed to. */
    static final class Unit {
        final String name; final int dimensions,decimals; final BigDecimal size;
        /** Weighed by length and bar dia, which counts twice. */ final boolean steel;
        /** What each length is rounded up to for billing, in metres; null for as measured. */ final BigDecimal round; private final Shape shape; /** A quantity can stand without its sizes, as another app gave it. */ final boolean given;
        private Unit(String name,int dimensions,String size,int decimals) { this.name=name; this.dimensions=dimensions; this.size=new BigDecimal(size); this.decimals=decimals; steel=false; round=null; shape=null; given=false; }
        private Unit(Unit of,Item item) {
            name=of.name; shape=item.shape; steel=shape.steel(name,item.name); dimensions=steel?2:of.dimensions; size=steel?new BigDecimal(name.equals("MT")?"0.162":"0.000162"):of.size;
            // Until 2.0 these three were billed to three decimals, and what was finalised then stays so.
            given=item.given>0; decimals=given?item.given:item.exact && (name.equals("cu m") || name.equals("MT") || name.equals("brass"))?3:of.decimals;
            round=item.round>0 && !item.metric && !steel?new BigDecimal(item.round).multiply(new BigDecimal("0.0254")):null;
        }
        /** A length as it is billed. One that is fixed, or under a foot, is a thickness and stays. */
        BigDecimal billed(int side,BigDecimal length) {
            if(round==null || !shape.fixed[side].isEmpty() || length.abs().compareTo(new BigDecimal("0.3047"))<0) return length;
            return length.divide(round,9,RoundingMode.HALF_UP).setScale(0,RoundingMode.UP).multiply(round);
        }
    }
    /** What lengths can be rounded up to for billing, in inches. */
    static final int[] ROUNDS={0,3,6,9,12};
    static final Map<String,Unit> UNITS=new LinkedHashMap<>();
    static {
        for(Unit unit:new Unit[]{
            new Unit("Nos",0,"1",2), new Unit("Rft",1,"0.3048",2), new Unit("sq ft",2,"0.09290304",2), new Unit("cu ft",3,"0.028316846592",2),
            new Unit("brass",3,"2.8316846592",2), new Unit("Rm",1,"1",2), new Unit("sq m",2,"1",2), new Unit("cu m",3,"1",2),
            new Unit("kg",0,"1",2), new Unit("MT",0,"1",2), new Unit("bag",0,"1",2), new Unit("set",0,"1",2), new Unit("day",0,"1",2), new Unit("LS",0,"1",2)
        }) UNITS.put(unit.name,unit);
    }

    /** A kind of work with its rate. The key stays the same in every version of a list, which is how rates find their items. */
    static final class Item {
        String key,name="",unit="Nos"; /** Null until one is set. */ BigDecimal rate; Shape shape=new Shape();
        /** Only in a bill: what lengths are rounded up to, in inches; 0 for as measured. */ int round; /** Only in a bill from another app: the decimals of its quantities, which stand without sizes; 0 for others. */ int given;
        /** Of the bill it is in, set as that is read: finalised with three decimals, and in metres. */ boolean exact,metric;
        Item(String key) { this.key=key; }
        Item copy() { Item item=new Item(key); item.name=name; item.unit=unit; item.rate=rate; item.shape=shape.copy(); item.round=round; item.given=given; return item; }
    }

    /** Items with rates. Versions of one list share a family. */
    static final class ItemList {
        final String id,family; final int version; final long created; String name="";
        /** Whom the last quotation made from it was for, for what work and under which number. */ String client="",work="",number="";
        final List<Item> items=new ArrayList<>();
        ItemList(String id,String family,int version,long created) { this.id=id; this.family=family; this.version=version; this.created=created; }
        String title() { return (name.isEmpty()?"Rate list":name)+" v"+version; }
        Item item(String key) { for(Item item:items) if(item.key.equals(key)) return item; return null; }
    }

    /** One measurement: description, nos, length, breadth and height, as in ARLU's site measurements. Lengths are in metres. */
    static final class Row {
        final String id; String[] cells; Mark mark=new Mark();
        Row(String id,String... cells) { this.id=id; this.cells=cells; }
    }

    /** An item in a bill, with a copy of its rate, so that later changes to the list leave the bill alone. */
    static final class Entry {
        Item item; final List<Row> rows=new ArrayList<>();
        /** What earlier bills of this work have billed of it, in the unit of the item; null for nothing. */ BigDecimal before; /** It was billed in a unit that does not turn into this one, so that nothing can be subtracted. */ boolean clash;
        /** For an item that is paid in stages: the payment schedule, the stages this bill bills, those its original does if it is a correction copy, and the quantity of the agreement. */
        final List<Stage> plan=new ArrayList<>(); final java.util.Set<String> due=new java.util.LinkedHashSet<>(); java.util.Set<String> was; BigDecimal agreed;
        /** What earlier bills of the agreement have billed: the stages with their percentages, the amount, and the quantity last measured. */
        final java.util.Map<String,BigDecimal> done=new LinkedHashMap<>(); BigDecimal paid=BigDecimal.ZERO,last;
        /** The measurements `last` is the total of, with their item as that bill had it, and which bill that is. Null in bills finalised before these were kept. */ Entry from; String in="",/** The id of the bill it was measured in, that of the original if it was corrected since. */ origin="";
        /** It goes by the quantity of the agreement, whatever is measured, as running bills do until the final one. */ boolean estimate;
        /** The stages that any other bill has, and which one. */ final java.util.Map<String,String> taken=new LinkedHashMap<>();
        Entry(Item item) { this.item=item; }
        boolean staged() { return !plan.isEmpty(); }
        Row row(String id) { for(Row row:rows) if(row.id.equals(id)) return row; return null; }
    }

    /** What the contractor may fill in about themself, in the order it is asked for: the stored name and the one shown. */
    static final String[][] PROFILE={{"name","Business name"},{"person","Contact person"},{"registration","GSTIN or registration no."},{"phone","Phone"},{"email","Email"},{"address","Address"}};

    /** The lines printed under the business name; those left empty are skipped. */
    static List<String> letterhead(java.util.Map<String,String> profile) {
        List<String> lines=new ArrayList<>();
        String address=profile.getOrDefault("address",""),registration=profile.getOrDefault("registration","");
        if(!address.isEmpty()) lines.add(address);
        List<String> reach=new ArrayList<>();
        for(String name:new String[]{"phone","email"}) if(!profile.getOrDefault(name,"").isEmpty()) reach.add(profile.get(name));
        if(!reach.isEmpty()) lines.add(String.join("   ·   ",reach));
        if(!registration.isEmpty()) lines.add("GSTIN / Reg. no. "+registration);
        return lines;
    }

    /** What stands under a quotation until the contractor writes their own. */
    static final String[] TERMS={"This quotation is valid for 30 days from its date.",
        "Payment is for the work measured at site, against running account bills.","Work not listed above is charged extra, at a rate agreed before it starts."};

    /** The financial year of a date, April to March, as 2026–27; empty if it is not a date. */
    static String year(String date) {
        try { java.time.LocalDate day=java.time.LocalDate.parse(date); int first=day.getMonthValue()>=4?day.getYear():day.getYear()-1; return first+"–"+String.format(java.util.Locale.ROOT,"%02d",(first+1)%100); }
        catch(java.time.DateTimeException none) { return ""; }
    }
    /** The years these bills or estimates are of, the latest first. */
    static List<String> years(List<Book> books) {
        java.util.TreeSet<String> years=new java.util.TreeSet<>(java.util.Collections.reverseOrder());
        for(Book book:books) if(!year(book.date).isEmpty()) years.add(year(book.date));
        return new ArrayList<>(years);
    }

    /** How far a bill or an estimate has come. A finalised one cannot be edited until its status is changed again. */
    static final String[][] STATUSES={{"draft","Draft"},{"processing","Under processing"},{"final","Finalised"}};
    static String[] status(String name) { for(String[] status:STATUSES) if(status[0].equals(name)) return status; return STATUSES[0]; }
    static boolean locked(Book book) { return book.status.equals("final"); }
    /** Puts a measurement in, or changes the one of this id. The figures of one taken on site stay, unless its seal is given up or this is a correction copy. */
    static void measure(Book book,Entry entry,String id,String[] cells,Seal fresh,boolean unseal) {
        Row old=entry.row(id);
        if(old==null) { Row row=new Row(id,cells); row.mark=Mark.fresh(fresh); if(correction(book)) row.mark.change=Mark.ADDED; entry.rows.add(row); return; }
        if(old.mark.gone()) throw new Sealed("It is taken out of this correction copy. Put it back first.");
        if(!correction(book) && old.mark.seal!=null && !unseal && !Mark.sizes(old.cells,cells)) throw new Sealed("It was taken on site, so its figures stay. Make a correction copy, or edit it without its GPS tag.");
        old.mark.edit(old.cells,cells,correction(book),fresh); old.cells=cells;
    }
    static void unseal(Entry entry,String id) { Row row=entry.row(id); if(row!=null) row.mark.seal=null; }
    /** Deletes a measurement; in a correction copy one of the original stays on show, crossed out. */
    static void unmeasure(Book book,Entry entry,String id) {
        Row row=entry.row(id); if(row==null) return;
        if(correction(book)) { if(row.mark.remove()) entry.rows.remove(row); else { if(row.mark.was!=null) { row.cells=row.mark.was; row.mark.seal=row.mark.wasSeal; row.mark.back(); } row.mark.change=Mark.GONE; } return; }
        if(row.mark.seal!=null) throw new Sealed("It was taken on site and cannot be deleted. Make a correction copy, or take its GPS tag off first.");
        entry.rows.remove(row);
    }
    static void remove(Book book,String key) {
        Entry entry=book.entry(key); if(entry==null) return;
        if(entry.staged()) throw new Sealed("It is an item of the agreement. It is not printed while none of its stages is billed.");
        if(correction(book)) { for(Row row:new ArrayList<>(entry.rows)) unmeasure(book,entry,row.id); if(!entry.rows.isEmpty()) return; }
        for(Row row:entry.rows) if(row.mark.seal!=null) throw new Sealed("It has measurements taken on site, which cannot be deleted. Make a correction copy, or take their GPS tags off first.");
        book.entries.remove(entry);
    }
    static final class Sealed extends IllegalArgumentException { Sealed(String message) { super(message); } }
    static final class Finalised extends IllegalArgumentException { Finalised() { super("It is finalised. Change its status to edit it."); } }

    /** The kind of a book that is an estimate and not a bill. */
    static final String ESTIMATE="estimate";
    static boolean estimate(Book book) { return book.kind.equals(ESTIMATE); }
    static String open(Book book) { return estimate(book)?"not priced":"not billed"; }
    /** Puts the work of an estimate into this new bill, with or without its measurements. The estimate stays as it is. */
    static void convert(Book from,Book bill,boolean measures,java.util.function.Supplier<String> ids) {
        bill.work=from.work; bill.client=from.client; bill.clientId=from.clientId; bill.project=from.project; bill.contractor=from.contractor; bill.imperial=from.imperial; bill.rates=from.rates; bill.list=from.list; bill.discount=from.discount; bill.from=label(from);
        bill.entries.clear();
        for(Entry entry:from.entries) {
            Entry copy=new Entry(entry.item.copy()); bill.entries.add(copy);
            if(measures) for(Row row:entry.rows) if(!row.mark.gone()) { Row same=new Row(ids.get(),row.cells.clone()); same.mark=row.mark.plain(); copy.rows.add(same); }
        }
    }

    /** Makes this new book the correction copy of another: the same work and measurements, with every change to them marked. The original stays as it is. */
    static void correct(Book from,Book copy,int count) {
        convert(from,copy,false,null); copy.kind=from.kind; copy.from=from.from; copy.date=from.date; copy.sheet=""; copy.taken=from.taken; copy.of=label(from); copy.number=from.number+"-C"+count; copy.net=from.net; copy.deal=from.deal; copy.agreement=from.agreement; copy.entries.clear();
        for(Entry entry:from.entries) { Entry same=new Entry(entry.item.copy()); copy.entries.add(same); if(entry.staged()) { same.plan.addAll(Stage.copy(entry.plan)); same.due.addAll(entry.due); same.was=new java.util.LinkedHashSet<>(entry.due); same.agreed=entry.agreed; } for(Row row:entry.rows) if(!row.mark.gone()) { Row one=new Row(row.id,row.cells.clone()); one.mark=row.mark.plain(); same.rows.add(one); } }
    }
    static boolean correction(Book book) { return !book.of.isEmpty(); }
    static int changed(Book book) { int count=0; for(Entry entry:book.entries) for(Row row:entry.rows) if(!row.mark.change.isEmpty()) count++; for(Entry entry:book.entries) for(Claim one:claims(entry)) if(!one.change.isEmpty()) count++; return count; }
    /** The latest measurement that was taken on site, which is where the bill is tagged; null if none was. */
    static Seal latest(Book book) { Seal latest=null; for(Row row:sheet(book)) latest=BillCode.later(latest,row.mark.seal); return latest; }
    static int measured(Book book) { return sheet(book).size(); }
    /** The measurements that count on the sheet of a bill: its own, and those of earlier bills that it goes by. */
    static List<Row> sheet(Book book) { List<Row> all=new ArrayList<>(); for(Entry entry:book.entries) { for(Row row:entry.rows) if(!row.mark.gone()) all.add(row); Entry past=shown(entry)?carried(entry):null; if(past!=null) all.addAll(past.rows); } return all; }
    /** The measurements of an earlier bill that this one bills the item by; null if it has its own, or goes by the agreement. */
    static Entry carried(Entry entry) { return entry.staged() && !entry.estimate && entry.from!=null && entry.last!=null && !sum(entry).taken?entry.from:null; }
    private static void carry(Entry here,Entry billed,Book bill,String origin) {
        Entry from=new Entry(billed.item.copy()); from.item.exact=billed.item.exact; from.item.metric=billed.item.metric; BillCode by=bill.taken.isEmpty()?null:BillCode.read(bill.taken); String arto=by!=null && by.get("Sheet").equals(digest(bill))?BillCode.device("ARTO",by.get("Taken"),by.phone):"";
        for(Row row:billed.rows) if(!row.mark.gone()) { Row same=new Row(row.id,row.cells.clone()); same.mark=row.mark.plain(); if(same.mark.phone().isEmpty()) same.mark.by=arto; from.rows.add(same); }
        here.from=from; here.in=dated(bill); here.origin=origin;
    }
    /** What its QR code says, after the name of the app. */
    static String codeTitle(Book book) { return label(book)+(locked(book)?"":", "+status(book.status)[1]); }
    /** `phone` and `model` are of the phone this runs on. */
    static String[] codeLines(Book book,String phone,String model) { return new String[]{"Date: "+book.date,"Amount: "+codeAmount(book),BillCode.gps(latest(book)),"Measured: "+measuredOn(book,phone,model),BillCode.saved(book.saved)}; }
    /** The phones it was measured on. ARTO signs what it sends, which vouches for all of it until a figure is changed here. */
    static String measuredOn(Book book,String phone,String model) {
        List<Mark> marks=new ArrayList<>(); for(Row row:sheet(book)) marks.add(row.mark);
        BillCode by=book.taken.isEmpty()?null:BillCode.read(book.taken); return BillCode.measured(by==null?"":BillCode.device("ARTO",by.get("Taken"),by.phone)+(by.get("Sheet").equals(digest(book))?"":", edited since"),"COBIT",phone,model,marks);
    }
    private static String digest(Book book) { List<String> all=new ArrayList<>(); for(Entry entry:book.entries) for(Row row:entry.rows) if(!row.mark.gone()) all.add(SiteFile.line(entry.item.key,row.id,row.cells)); return SiteFile.digest(all); }
    static String codeAmount(Book book) { return "INR "+total(book).amount.toPlainString(); }
    /** What to tell of a code that holds, against the bills here. `mine` is the fingerprint of this phone. */
    static String checked(BillCode code,String mine,List<Book> books) {
        if(!code.phone.equals(mine)) return "It was made on another phone. Compare the phone's fingerprint with that on earlier bills from the same person.";
        String title=code.title().replaceFirst("^COBIT ","").replaceFirst(", (Draft|Under processing)$",""); Book found=null;
        for(Book book:books) if(!estimate(book) && label(book).equals(title) && book.date.equals(code.get("Date")) && (found==null || BillCode.saved(book.saved).endsWith(code.get("Saved")))) found=book;
        if(found==null) return "It was made on this phone, but the bill is no longer here.";
        return BillCode.saved(found.saved).endsWith(code.get("Saved")) && codeAmount(found).equals(code.get("Amount"))?"It was made on this phone, and the bill here is as it was then.":"It was made on this phone, but the bill here was changed since. It is now ₹ "+money(total(found).amount)+".";
    }
    static int sealed(Book book) { int count=0; for(Entry entry:book.entries) for(Row row:entry.rows) if(row.mark.seal!=null && !row.mark.gone()) count++; return count; }
    /** Tells the items how this bill is reckoned. Run whenever it is read. */
    static Book settle(Book book) { for(Entry entry:book.entries) { entry.item.exact=book.exact; entry.item.metric=!book.imperial; if(estimate(book) || !book.office.isEmpty()) entry.item.round=0; } return book; }
    static boolean rounded(Book book) { for(Entry entry:book.entries) if(unit(entry.item).round!=null) return true; return false; }

    /** What a contractor's bill can be: the stored name, the title printed on it and the short one. */
    static final String[][] KINDS={{"running","Running Account Bill","RA Bill"},{"final","Final Bill","Final Bill"},{"only","First and Final Bill","First and Final Bill"},{ESTIMATE,"Estimate","Estimate"}};
    static String[] kind(String name) { for(String[] kind:KINDS) if(kind[0].equals(name)) return kind; return KINDS[0]; }
    static String label(Book book) { return (kind(book.kind)[2]+" "+book.number).trim(); }

    static final class Book {
        /** An earlier bill of its agreement was the final one. */ boolean ended;
        final String id; final long created; /** When it was last changed; 0 if that was before 2.7, when it was not noted. */ long saved;
        String work="",client="",number="",contractor="",date="",rates="",list="",kind="running",status="draft",/** The measurements from the site it was made from. */ sheet="",/** What ARTO signed when it sent them, with the fingerprint of its phone. */ taken="",/** The bill this is a correction copy of; empty in an original. */ of="",/** The estimate it was made from. */ from="",/** The client in the client list, if they are in it. */ clientId="",/** The project it is filed under; empty for none, null until it is looked up. */ project="",/** The agreement of the office it is billed by, whatever its version; empty for the contractor's own. */ office="",/** The contract whose payment schedule it follows, whatever its version, and what that is called; empty for a bill of measured work. */ deal="",agreement="",/** What was printed as the client when this was finalised. Later changes to the client leave it alone. */ billed=""; boolean imperial; /** It was finalised while three decimals were still in use. */ boolean exact; /** Percent taken off the total; null for none. */ BigDecimal discount;
        /** It measures all work to date, and what earlier bills have billed is subtracted. Bills from before 2.6 do not. */ boolean net; /** The bills subtracted, as they are printed, and those left out because they are not finalised. */ final List<String> earlier=new ArrayList<>(),waiting=new ArrayList<>();
        final List<Entry> entries=new ArrayList<>();
        Book(String id,long created) { this.id=id; this.created=created; }
        Entry entry(String key) { for(Entry entry:entries) if(entry.item.key.equals(key)) return entry; return null; }
    }

    /** What an item comes to. The amount is null while a rate is missing or a measurement does not suit the unit. */
    static final class Sum { /** All that is measured, and what of it this bill bills. */ BigDecimal measured=BigDecimal.ZERO,quantity=BigDecimal.ZERO,amount; int wrong; /** Something was subtracted. */ boolean less; /** For an item paid in stages: the whole value of it, and what of that is due to date. */ BigDecimal value,due; /** It was measured here. */ boolean taken; }
    static final class Total { /** Before the discount, the discount, and what is left to pay. */ BigDecimal gross=BigDecimal.ZERO,less=BigDecimal.ZERO,amount; /** Items that could not be billed. */ int open; }

    private Cobit() { }

    /** How this item is measured and billed. */
    static Unit unit(Item item) { return new Unit(unit(item.unit),item); }
    static Unit unit(String name) { Unit unit=UNITS.get(name); return unit==null?UNITS.get("Nos"):unit; }

    private static BigDecimal metres(String stored) { return stored.isEmpty()?null:new BigDecimal(stored); }

    /**
     * The quantity of one row in this unit, rounded as it is printed, so that a bill can be checked by hand.
     * Null when the row holds no figures; throws when its dimensions are not those of the unit.
     */
    static BigDecimal quantity(String[] cells,Unit unit) {
        BigDecimal nos=Measurement.count(cells[1]),product=nos==null?BigDecimal.ONE:nos;
        int dimensions=0;
        for(int i=2;i<5;i++) {
            BigDecimal side=metres(cells[i]);
            if(side==null) continue;
            product=product.multiply(unit.billed(i-2,side),MATH); dimensions++;
            if(unit.steel && i==3) product=product.multiply(side,MATH);
        }
        if(dimensions==0 && nos==null) return null;
        // Steel that was weighed, or a quantity from another app.
        if(dimensions==0 && (unit.steel || unit.given)) return product.setScale(unit.decimals,RoundingMode.HALF_UP);
        if(dimensions!=unit.dimensions) throw new IllegalArgumentException(needs(unit));
        return product.divide(unit.size,MATH).setScale(unit.decimals,RoundingMode.HALF_UP);
    }

    static String needs(Unit unit) {
        return unit.name+" needs "+(unit.steel?"a length and a bar dia, or only the weight under Nos":unit.dimensions==0?"only Nos":unit.dimensions==1?"one length":unit.dimensions==2?"two lengths":"three lengths");
    }

    static Sum sum(Entry entry) {
        Sum sum=new Sum(); Unit unit=unit(entry.item); boolean any=false;
        for(Row row:entry.rows) try {
            if(row.mark.gone()) continue;
            BigDecimal quantity=quantity(row.cells,unit);
            if(quantity!=null) { sum.measured=sum.measured.add(quantity); any=true; }
        } catch(IllegalArgumentException | ArithmeticException error) { sum.wrong++; }
        sum.quantity=sum.measured; sum.taken=any;
        if(entry.staged()) { stages(entry,sum); return sum; }
        // An item that is not measured yet has not shrunk to nothing.
        if(any && entry.clash) sum.wrong++;
        if(any && entry.before!=null) { sum.quantity=sum.measured.subtract(entry.before); sum.less=true; }
        if(sum.wrong==0 && entry.item.rate!=null) sum.amount=sum.quantity.multiply(entry.item.rate).setScale(2,RoundingMode.HALF_UP);
        return sum;
    }

    // Bills by a payment schedule

    /** What is due to date for an item paid in stages, less what was billed before. Its quantity is what was measured, here or in an earlier bill, and until then that of the agreement. */
    private static void stages(Entry entry,Sum sum) {
        boolean known=sum.taken || entry.last!=null || entry.agreed!=null,asked=!entry.due.isEmpty() || !entry.estimate && (sum.taken || known && entry.paid.signum()!=0); int decimals=unit(entry.item).decimals;
        if(!sum.taken) sum.quantity=sum.measured=known?(entry.last!=null?entry.last:entry.agreed).setScale(decimals,RoundingMode.HALF_UP):BigDecimal.ZERO;
        if(entry.estimate) sum.quantity=entry.agreed.setScale(decimals,RoundingMode.HALF_UP);
        if(sum.wrong==0 && known && entry.item.rate!=null) {
            sum.value=sum.quantity.multiply(entry.item.rate).setScale(2,RoundingMode.HALF_UP); BigDecimal percent=BigDecimal.ZERO;
            // A stage that was billed counts by the agreement as it is now, or as it was if it is no longer in it.
            for(java.util.Map.Entry<String,BigDecimal> one:entry.done.entrySet()) { Stage now=Stage.of(entry.plan,one.getKey()); percent=percent.add(now==null?one.getValue():now.percent); }
            for(String id:entry.due) { Stage now=Stage.of(entry.plan,id); if(now!=null && !entry.done.containsKey(id)) percent=percent.add(now.percent); }
            sum.due=Stage.part(sum.value,percent);
        }
        if(!asked && sum.wrong==0) sum.amount=BigDecimal.ZERO.setScale(2); else if(sum.due!=null) sum.amount=sum.due.subtract(entry.paid);
    }
    /** One line of what is billed for an item paid in stages; `change` says what a correction copy did to it. A line without a stage settles what earlier bills charged. */
    static final class Claim { final Stage stage; final BigDecimal amount; final String change; Claim(Stage stage,BigDecimal amount,String change) { this.stage=stage; this.amount=amount; this.change=change; } }
    static final String SETTLED="Earlier stages, adjusted to this quantity and rate";
    /** What this bill bills of an item, stage by stage. The lines that are not taken out add up to its amount. */
    static List<Claim> claims(Entry entry) {
        List<Claim> claims=new ArrayList<>(); if(!entry.staged()) return claims; Sum sum=sum(entry); BigDecimal left=sum.amount;
        for(Stage stage:entry.plan) {
            boolean here=entry.due.contains(stage.id),was=entry.was!=null && entry.was.contains(stage.id); if(!here && !was) continue;
            BigDecimal amount=sum.value==null || entry.done.containsKey(stage.id)?null:Stage.part(sum.value,stage.percent); if(here && amount!=null && left!=null) left=left.subtract(amount);
            claims.add(new Claim(stage,amount,here==was || entry.was==null?"":here?Mark.ADDED:Mark.GONE));
        }
        if(left==null || left.signum()==0) return claims;
        // A paisa or two is only rounding, and goes to the last stage billed.
        if(entry.paid.signum()==0 || left.abs().compareTo(new BigDecimal("0.05"))<=0) for(int i=claims.size()-1;i>=0;i--) { Claim one=claims.get(i); if(one.amount!=null && !one.change.equals(Mark.GONE)) { claims.set(i,new Claim(one.stage,one.amount.add(left),one.change)); return claims; } }
        claims.add(new Claim(null,left,"")); return claims;
    }
    /** Where the quantity of an item paid in stages comes from. */
    static String basis(Entry entry) {
        Sum sum=sum(entry); boolean site=sum.taken || entry.last!=null;
        if(entry.estimate) return "by the agreement"+(site?", measured "+figure(sum.measured,unit(entry.item))+" for the final bill":""); return site?"measured":"by the agreement, not measured yet";
    }
    static final String FINAL="final",WAITS="the final bill";
    /** Whether a stage has to wait for the final bill. */
    static boolean waits(Book book,Stage stage) { return stage.last() && book.kind.equals("running") && !book.ended; }
    /** Makes it a bill of another type. A running bill does not keep a stage that has to wait. */
    static void turn(Book book,String kind) { book.kind=kind(kind)[0]; for(Entry entry:book.entries) for(Stage stage:entry.plan) if(waits(book,stage)) entry.due.remove(stage.id); }
    /** Whether an agreement has its final bill, be it a draft. */
    static boolean closed(String deal,List<Book> all) { for(Book one:all) if(one.deal.equals(deal) && one.kind.equals(FINAL) && !correction(one)) return true; return false; }
    /** Bills all the stages that are left, but the retention, which is due later. */
    static void finish(Book book) { for(Phase phase:phases(book)) if(!phase.stage.retention()) for(Entry entry:phase.open) entry.due.add(phase.stage.id); }
    /** Whether an item has a place in the print: one paid in stages only when something of it is billed. */
    static boolean shown(Entry entry) { return !entry.staged() || !claims(entry).isEmpty(); }
    /** Bills a stage of an item, or no longer. The advance is that of all the items together. */
    static void claim(Book book,String key,String stage,boolean on) {
        Entry entry=book.entry(key); if(entry==null || Stage.of(entry.plan,stage)==null) throw new IllegalArgumentException("That stage is no longer there");
        if(Stage.of(entry.plan,stage).advance()) for(Entry other:book.entries) if(other!=entry && Stage.of(other.plan,stage)!=null) {
            if(!on) other.due.remove(stage); else if(!other.taken.containsKey(stage) && !other.done.containsKey(stage) && other.item.rate!=null && (other.agreed!=null || other.last!=null || sum(other).taken)) other.due.add(stage);
        }
        if(!on) { entry.due.remove(stage); return; }
        if(waits(book,Stage.of(entry.plan,stage))) throw new Sealed("That stage is billed only in the final bill."); if(entry.taken.containsKey(stage)) throw new Sealed("That stage is in "+entry.taken.get(stage)+" already."); entry.due.add(stage);
    }
    /** A stage that is still to be billed: the items it is open for, what each of them and all together would bill, and how many have no quantity or rate to bill it by. */
    static final class Phase { final Stage stage; final List<Entry> open=new ArrayList<>(); final List<BigDecimal> each=new ArrayList<>(); BigDecimal all; int blank; Phase(Stage stage) { this.stage=stage; } }
    /** The stages this new bill of an agreement could bill, in the order of its payment schedule. Those that every item has been billed for are left out. */
    static List<Phase> phases(Book book) {
        List<Phase> phases=new ArrayList<>(); List<Stage> plan=new ArrayList<>(); for(Entry entry:book.entries) for(Stage stage:entry.plan) if(Stage.of(plan,stage.id)==null) plan.add(stage);
        for(Stage stage:plan) {
            if(waits(book,stage)) continue; Phase phase=new Phase(stage);
            for(Entry entry:book.entries) {
                if(Stage.of(entry.plan,stage.id)==null || entry.due.contains(stage.id) || entry.done.containsKey(stage.id) || entry.taken.containsKey(stage.id)) continue;
                entry.due.add(stage.id); Sum sum=sum(entry); entry.due.remove(stage.id); if(sum.amount==null) { phase.blank++; continue; }
                Total total=new Total(); total.gross=sum.amount; phase.open.add(entry); phase.each.add(less(total,book.discount).amount);
            }
            Total total=new Total(); total.gross=BigDecimal.ZERO; for(Entry entry:phase.open) { entry.due.add(stage.id); total.gross=total.gross.add(sum(entry).amount); entry.due.remove(stage.id); } phase.all=less(total,book.discount).amount;
            if(!phase.open.isEmpty() || phase.blank>0) phases.add(phase);
        }
        return phases;
    }
    /** Bills a completed stage for these items, or for every item it is open for. */
    static void complete(Book book,String stage,java.util.Collection<String> items) {
        for(Phase phase:phases(book)) if(phase.stage.id.equals(stage)) {
            List<String> open=new ArrayList<>(); for(Entry entry:phase.open) open.add(entry.item.key);
            if(phase.stage.advance()) items=null; if(items!=null && !open.containsAll(items)) throw new Sealed("That stage is billed already, or has no quantity yet."); if(items!=null) open.retainAll(items);
            if(open.isEmpty()) throw new Sealed("That stage has no quantity or rate to bill it by yet."); for(String key:open) claim(book,key,stage,true); return;
        }
        throw new Sealed("That stage is billed already.");
    }
    /** Lays the items and the payment schedule of an agreement into its bill. What was measured and ticked stays, and so do items that are not in the agreement. */
    static void follow(Book book,Contract contract) {
        book.deal=contract.family; book.agreement=contract.label(); book.net=true; List<Entry> before=new ArrayList<>(book.entries); book.entries.clear();
        for(Contract.Line line:contract.lines) {
            Entry fresh=new Entry(line.item.copy()); fresh.plan.addAll(Stage.copy(contract.stages)); fresh.agreed=line.quantity; book.entries.add(fresh);
            for(Entry old:before) if(old.item.key.equals(line.item.key)) { fresh.item.round=old.item.round; fresh.rows.addAll(old.rows); for(String id:old.due) if(Stage.of(fresh.plan,id)!=null) fresh.due.add(id); fresh.was=old.was; }
        }
        for(Entry old:before) if(book.entry(old.item.key)==null && (!old.staged() || !old.due.isEmpty() || !old.rows.isEmpty())) book.entries.add(old);
    }

    /** Whether earlier bills can be subtracted from this one: from a running or a final bill, but a first and final one has none before it. */
    static boolean follows(Book book) { return book.office.isEmpty() && (book.kind.equals("running") || book.kind.equals("final")); }
    /** The same payment schedule, or for measured work the same name of work for the same client. */
    private static boolean sameWork(Book one,Book other) {
        if(!one.deal.isEmpty() || !other.deal.isEmpty()) return one.deal.equals(other.deal);
        if(!Client.same(one.work,other.work)) return false;
        return !one.clientId.isEmpty() && one.clientId.equals(other.clientId) || one.client.trim().equalsIgnoreCase(other.client.trim());
    }
    private static boolean earlier(Book one,Book other) { int by=one.date.compareTo(other.date); return by<0 || by==0 && one.created<other.created; }
    static boolean corrects(Book copy,Book original) { return correction(copy) && copy.of.equals(label(original)) && copy.number.startsWith(original.number+"-C") && sameWork(copy,original); }
    /**
     * Finds what earlier bills have billed, among all there are. Those that count are finalised running bills of the same work and client with an
     * earlier date, or made earlier on the same day. The latest finalised correction copy of one stands in its place.
     */
    static void subtract(Book book,List<Book> all) {
        book.earlier.clear(); book.waiting.clear(); book.ended=false; for(Entry entry:book.entries) { entry.before=null; entry.clash=false; entry.done.clear(); entry.paid=BigDecimal.ZERO; entry.last=null; entry.from=null; entry.in=""; entry.origin=""; entry.taken.clear(); entry.estimate=entry.staged() && entry.agreed!=null && book.kind.equals("running"); }
        // A correction copy stands where its original does.
        Book place=book; if(correction(book)) for(Book other:all) if(!correction(other) && corrects(book,other)) place=other;
        if(!book.deal.isEmpty()) for(Book other:all) if(!other.id.equals(book.id) && !other.id.equals(place.id) && !correction(other) && !estimate(other) && sameWork(other,book)) {
            Book counts=counting(other,book,all); for(Entry one:counts.entries) { Entry here=book.entry(one.item.key); if(here!=null) for(String id:one.due) here.taken.put(id,label(counts)); }
        }
        if(!book.net || !follows(book)) return;
        List<Book> before=new ArrayList<>(); for(Book other:all) if(!other.id.equals(book.id) && !other.id.equals(place.id) && (other.kind.equals("running") || !book.deal.isEmpty() && other.kind.equals(FINAL)) && other.office.isEmpty() && !correction(other) && sameWork(other,book) && earlier(other,place)) before.add(other);
        before.sort((a,b)->a.date.equals(b.date)?Long.compare(a.created,b.created):a.date.compareTo(b.date));
        // The bills that count, and the items any of them measured itself.
        java.util.Set<String> counted=new java.util.HashSet<>(),live=new java.util.HashSet<>();
        for(Book other:before) {
            if(!locked(other)) { book.waiting.add(dated(other)); continue; }
            Book counts=counting(other,book,all); counted.add(other.id); for(Book one:new Book[]{other,counts}) for(Entry entry:one.entries) if(!entry.rows.isEmpty()) live.add(entry.item.key);
            // From the final bill on, the quantity measured at site counts.
            if(!book.deal.isEmpty() && counts.kind.equals(FINAL)) book.ended=true; if(book.ended) for(Entry entry:book.entries) entry.estimate=false;
            book.earlier.add(dated(counts));
            for(Entry billed:counts.entries) {
                Sum sum=sum(billed); if(sum.amount==null) continue;
                Entry here=book.entry(billed.item.key);
                if(billed.staged()) {
                    if(here==null || !here.staged()) continue;
                    for(String id:billed.due) { Stage stage=Stage.of(billed.plan,id); if(stage!=null) here.done.put(id,stage.percent); }
                    here.paid=here.paid.add(sum.amount); if(sum.taken) { here.last=sum.measured; carry(here,billed,counts,other.id); }
                    // It copied an area measured before it. While the bill of that counts, its measurement does as it is now, corrected or not; the copy is for when that bill is gone.
                    else if(billed.last!=null && !(billed.origin.isEmpty()?live.contains(billed.item.key):counted.contains(billed.origin))) { here.last=sum.measured; here.from=billed.from; here.in=billed.in; here.origin=billed.origin; }
                    // Never beside a quantity they do not add up to.
                    if(here.from!=null && sum(here.from).measured.compareTo(here.last)!=0) { here.from=null; here.in=""; } continue;
                }
                if(sum.quantity.signum()==0) continue; if(here!=null && here.staged()) here=null;
                // The same item from another list has another key.
                if(here==null) for(Entry entry:book.entries) if(here==null && !entry.staged() && Client.same(entry.item.name,billed.item.name) && unit(entry.item).name.equals(unit(billed.item).name) && counts.entry(entry.item.key)==null) here=entry;
                if(here==null) continue;
                BigDecimal quantity=turned(sum.quantity,unit(billed.item),unit(here.item)); if(quantity==null) here.clash=true; else here.before=here.before==null?quantity:here.before.add(quantity);
            }
        }
    }
    /** The bill that has what this one bills by stages as measured work, so that it may be billed twice; empty if none has. */
    static String twice(Book book,List<Book> all) {
        if(!book.deal.isEmpty()) for(Book other:all) {
            if(!other.deal.isEmpty() || !other.office.isEmpty() || estimate(other) || correction(other)) continue;
            if(!(book.project!=null && !book.project.isEmpty() && book.project.equals(other.project)) && !(Client.same(book.work,other.work) && Client.same(book.client,other.client))) continue;
            for(Entry mine:book.entries) if(mine.staged() && !mine.due.isEmpty()) for(Entry one:counting(other,book,all).entries)
                if(sum(one).measured.signum()!=0 && (one.item.key.equals(mine.item.key) || Client.same(one.item.name,mine.item.name) && unit(one.item).name.equals(unit(mine.item).name))) return label(other);
        }
        return "";
    }
    /** The latest finalised correction copy of a bill, or the bill itself. A copy that is `but` does not count. */
    private static Book counting(Book bill,Book but,List<Book> all) { Book counts=bill; for(Book copy:all) if(!copy.id.equals(but.id) && locked(copy) && corrects(copy,bill) && (counts==bill || copy.created>counts.created)) counts=copy; return counts; }
    private static String dated(Book book) { return label(book)+" of "+BillPdf.day(book.date); }
    /** A quantity in another unit; null if one does not turn into the other. */
    private static BigDecimal turned(BigDecimal quantity,Unit from,Unit to) {
        if(from.name.equals(to.name)) return quantity.setScale(to.decimals,RoundingMode.HALF_UP);
        if(from.dimensions==0 || from.dimensions!=to.dimensions || from.steel || to.steel) return null;
        return quantity.multiply(from.size,MATH).divide(to.size,MATH).setScale(to.decimals,RoundingMode.HALF_UP);
    }
    /** What was taken off an item, for the line under it; empty if nothing was. */
    static String lessBefore(Entry entry) {
        Sum sum=sum(entry); Unit unit=unit(entry.item);
        if(entry.staged()) return entry.paid.signum()==0 || sum.due==null?"":"Due to date ₹ "+money(sum.due)+", less billed before ₹ "+money(entry.paid);
        if(entry.clash) return "Billed before in another unit, so it cannot be subtracted";
        return sum.less && sum.wrong==0?"To date "+figure(sum.measured,unit)+", less billed before "+figure(entry.before,unit):"";
    }

    /** What to say when an item comes to less than was billed of it; empty if none does. */
    static String shrunk(Book book) {
        for(Entry entry:book.entries) { Sum sum=sum(entry); if(sum.less && sum.quantity.signum()<0) return "Less is measured than was billed before. If this bill has new work only, choose that, and nothing is subtracted."; }
        return "";
    }

    static Total total(Book book) {
        Total total=new Total();
        for(Entry entry:book.entries) {
            Sum sum=sum(entry);
            if(sum.amount==null) total.open++; else total.gross=total.gross.add(sum.amount);
        }
        return less(total,book.discount);
    }
    /** Takes the discount off, if there is one. */
    static Total less(Total total,BigDecimal discount) {
        if(discount!=null) total.less=total.gross.multiply(discount).divide(new BigDecimal(100),2,RoundingMode.HALF_UP);
        total.amount=total.gross.subtract(total.less);
        return total;
    }

    /** Gives the bill the names, units and rates of this list. Returns how many of its items the list has no rate for; they stay as they were. */
    static int apply(Book book,ItemList list) {
        int missing=0;
        for(Entry entry:book.entries) {
            // The agreement says what an item paid in stages costs.
            if(entry.staged()) continue;
            Item item=list.item(entry.item.key);
            if(item==null || item.rate==null && entry.item.rate!=null) missing++; else { int round=entry.item.round,given=entry.item.given; entry.item=item.copy(); entry.item.round=round; entry.item.given=given; }
        }
        book.list=list.id; book.rates=list.title();
        return missing;
    }

    /** The next version of this list: the same items under a new number. */
    static ItemList duplicate(ItemList list,List<ItemList> all,String id,long now) {
        int last=list.version;
        for(ItemList other:all) if(other.family.equals(list.family)) last=Math.max(last,other.version);
        ItemList next=new ItemList(id,list.family,last+1,now);
        next.name=list.name;
        for(Item item:list.items) next.items.add(item.copy());
        return next;
    }

    /** A typed rate; null when blank. */
    static BigDecimal rate(String typed) {
        String text=typed.replaceAll("[,₹\\s]","");
        if(text.isEmpty()) return null;
        if(!text.matches("\\d{1,10}(\\.\\d{0,2})?|\\.\\d{1,2}")) throw new IllegalArgumentException("A rate is a number with up to two decimals");
        return new BigDecimal(text.endsWith(".")?text.substring(0,text.length()-1):text).setScale(2);
    }

    /** A typed discount in percent; null when it is blank or nothing. */
    static BigDecimal percent(String typed) {
        String text=typed.replaceAll("[%\\s]",""); if(text.isEmpty()) return null;
        if(!text.matches("\\d{1,3}(\\.\\d{0,2})?|\\.\\d{1,2}")) throw new IllegalArgumentException("A discount is a percentage from 0 to 100");
        BigDecimal value=new BigDecimal(text.endsWith(".")?text.substring(0,text.length()-1):text);
        if(value.compareTo(new BigDecimal(100))>0) throw new IllegalArgumentException("A discount is a percentage from 0 to 100");
        return value.signum()==0?null:value;
    }
    static String percent(Book book) { return percent(book.discount); }
    static String percent(BigDecimal discount) { return discount==null?"":discount.stripTrailingZeros().toPlainString(); }

    /** Rupees with Indian separators: 12,34,567.00 */
    static String money(BigDecimal value) {
        String text=value.abs().setScale(2,RoundingMode.HALF_UP).toPlainString();
        return (value.signum()<0?"−":"")+group(text.substring(0,text.length()-3))+text.substring(text.length()-3);
    }
    private static String group(String whole) {
        if(whole.length()<=3) return whole;
        String last=whole.substring(whole.length()-3),rest=whole.substring(0,whole.length()-3);
        return rest.replaceAll("(\\d)(?=(\\d\\d)+$)","$1,")+","+last;
    }

    /** A quantity to the unit's decimals; a plain count loses its zeros. */
    static String figure(BigDecimal quantity,Unit unit) {
        String text=quantity.abs().setScale(unit.decimals,RoundingMode.HALF_UP).toPlainString();
        int point=text.indexOf('.');
        String fraction=text.substring(point);
        if(unit.dimensions==0 && !unit.name.equals("MT")) fraction=fraction.replaceAll("\\.?0+$","");
        return (quantity.signum()<0?"−":"")+group(text.substring(0,point))+fraction;
    }

    /** What was typed for a measurement on the PC, read as the phone reads it. An untouched length keeps its exact value. */
    static String[] typed(String[] before,boolean imperial,String[] typed) {
        return typed(before,imperial,typed,new Item(""));
    }
    static String[] typed(String[] before,boolean imperial,String[] typed,Item item) {
        String[] cells=before==null?new String[]{"","","","",""}:before.clone();
        cells[0]=typed[0].trim();
        for(int i=1;i<5;i++) {
            String text=plain(typed[i]);
            if(text.length()>40) throw new IllegalArgumentException("Too long");
            if(i==1) { Measurement.count(text); cells[1]=text; continue; }
            if(text.equals(plain(length(item,i,cells[i],imperial)))) continue;
            BigDecimal value=item.shape.read(item.unit,item.name,i,text,imperial);
            cells[i]=value==null?"":value.toPlainString();
            String name=item.shape.names(item.unit,item.name)[i-2]; cells[0]=Measurement.noted(cells[0],name==null?new String[]{"Length","Breadth","Height"}[i-2]:name,text);
        }
        if(before!=null && Mark.sizes(before,cells)) return cells;
        return item.shape.settle(item.unit,item.name,cells);
    }
    /** A PC keyboard has other signs than ours. Between feet and inches a hyphen only joins. */
    private static String plain(String text) {
        return text.trim().replaceAll("[xX*]","×").replaceAll("^-|(?<!')\\s*-\\s*|(?<=')\\s+-\\s+","−");
    }
    static String length(Item item,int cell,String stored,boolean imperial) { return item.shape.show(item.unit,item.name,cell,stored,imperial); }
    /** A size as it is billed, rounded up if that is asked for. */
    static String billed(Item item,int cell,String stored,boolean imperial) { return stored.isEmpty()?"":length(item,cell,unit(item).billed(cell-2,metres(stored)).toPlainString(),imperial); }
    /** Whether rounding changes any size of this measurement. */
    static boolean grown(Item item,String[] cells) { Unit unit=unit(item); if(unit.round!=null) for(int i=2;i<5;i++) if(!cells[i].isEmpty() && unit.billed(i-2,metres(cells[i])).subtract(metres(cells[i])).abs().compareTo(new BigDecimal("0.0001"))>0) return true; return false; }
    /** Nos and sizes as they are multiplied, those left out aside. */
    static String sizes(Item item,String[] cells,boolean imperial,boolean billed) {
        StringBuilder text=new StringBuilder(cells[1]);
        for(int i=2;i<5;i++) if(!cells[i].isEmpty()) text.append(text.length()==0?"":" × ").append(billed?billed(item,i,cells[i],imperial):length(item,i,cells[i],imperial));
        return text.toString();
    }
    static String length(String stored,boolean imperial) { return Measurement.format(metres(stored),imperial); }
}
