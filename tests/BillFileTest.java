package local.dashboard;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;

/** Bills from another app's CSV file. All names and figures are made up. */
public final class BillFileTest {
    private static int count;
    private static void is(Object want,Object got) { count++; if(!String.valueOf(want).equals(String.valueOf(got))) throw new AssertionError("expected "+want+" but got "+got); }
    private static BillFile read(byte[] bytes) { int[] id={0}; return BillFile.read(bytes,"old.csv",true,LocalDate.of(2026,12,29),()->"b"+id[0]++); }
    private static BillFile read(String... lines) { return read(String.join("\n",lines).getBytes(StandardCharsets.UTF_8)); }
    private static void no(String part,byte[] bytes) { count++; try { read(bytes); } catch(SiteBill.No why) { if(!why.getMessage().contains(part)) throw new AssertionError(why.getMessage()); return; } throw new AssertionError("Was accepted: "+part); }
    private static void no(String part,String... lines) { no(part,String.join("\n",lines).getBytes(StandardCharsets.UTF_8)); }
    private static String total(BillFile.Bill bill) { return Cobit.total(bill.book).amount.toPlainString(); }
    private static String notes(BillFile.Bill bill) { return bill.wrong+String.join(" ",bill.notes); }
    private static void has(String part,String text) { count++; if(!text.contains(part)) throw new AssertionError("no \""+part+"\" in: "+text); }
    /** One bill of one line, and its wrong or its total. */
    private static String one(String head,String line) { BillFile.Bill bill=read(head,line).bills.get(0); return bill.wrong.isEmpty()?total(bill):bill.wrong; }

    private static void usual() throws Exception {
        BillFile file=read(Files.readAllBytes(Paths.get("assets/bills-example.csv"))); is(2,file.bills.size()); is(0,file.notes.size());
        BillFile.Bill first=file.bills.get(0),last=file.bills.get(1); is("",notes(first)); is("",notes(last)); is("90572.00",total(first)); is("10625.00",total(last));
        is("1 2026-04-05 Example Client Example House running old.csv",first.book.number+" "+first.book.date+" "+first.book.client+" "+first.book.work+" "+first.book.kind+" "+first.book.from); is("final 2026-05-12",last.book.kind+" "+last.book.date); is("draft",first.book.status);
        Cobit.Entry wall=first.book.entries.get(0),plaster=first.book.entries.get(1); is("[Ground floor walls, 2, 6, 0.230, 3]",java.util.Arrays.toString(wall.rows.get(0).cells).replace("6.00","6").replace("3.00","3")); is(0,wall.item.given);
        // An area without its sizes.
        is("[, 1250.5, , , ]",java.util.Arrays.toString(plaster.rows.get(0).cells)); is("1250.50 sq ft",Cobit.figure(Cobit.sum(plaster).quantity,Cobit.unit(plaster.item)).replace(",","")+" "+plaster.item.unit); is(2,plaster.item.given); is("not recorded",Cobit.measuredOn(first.book,"p","m"));
        is(true,last.book.imperial); is("125.00",Cobit.sum(last.book.entries.get(0)).quantity); is(false,first.book.imperial);
        // A bill made here still needs the sizes of an area.
        Cobit.Item own=new Cobit.Item("k"); own.unit="sq ft"; count++; try { Cobit.quantity(new String[]{"","5","","",""},Cobit.unit(own)); throw new AssertionError("Was accepted"); } catch(IllegalArgumentException needs) { }
        is(2,plaster.item.copy().given);
    }

    private static void layouts() {
        String[] same={"Bill No.;Bill Date;Party Name;Item Name;Qty;Unit;Price/Unit;Amount","7;5-Apr-2026;One;Tiles;10;Sq.Ft.;50;500","7;5-Apr-2026;One;Door;2;Nos;1,000;2,000"};
        for(char part:new char[]{';','\t','|'}) { BillFile file=read(String.join("\r\n",same).replace(';',part).getBytes(StandardCharsets.UTF_8)); is("1 2500.00 2026-04-05",file.bills.size()+" "+total(file.bills.get(0))+" "+file.bills.get(0).book.date); }
        String quoted="\"Bill No\",\"Date\",\"Item\",\"Qty\",\"Rate (₹)\",\"Amount (Rs.)\"\r\n\"7\",\"05/04/2026\",\"Tiles, 600 mm\nmatt \"\"A\"\"\",\"10\",\"₹ 1,25,000.50\",\"Rs. 12,50,005.00\"\r\n";
        for(byte[] bytes:new byte[][]{quoted.getBytes(StandardCharsets.UTF_8),("\uFEFF"+quoted).getBytes(StandardCharsets.UTF_8),("\uFEFF"+quoted).getBytes(StandardCharsets.UTF_16LE),("\uFEFF"+quoted).getBytes(StandardCharsets.UTF_16BE),("sep=,\r\n"+quoted).getBytes(StandardCharsets.UTF_8)}) { BillFile.Bill bill=read(bytes).bills.get(0); is("",notes(bill).replace("Items without a unit are in Nos, or in the unit their sizes give.","")); is("Tiles, 600 mm matt \"A\" 1250005.00",bill.book.entries.get(0).item.name+" "+total(bill)); }
        is("Café",read("Bill no,Item,Qty,Rate\n1,Café,1,5".getBytes(Charset.forName("windows-1252"))).bills.get(0).book.entries.get(0).item.name);
        // Details of the bill over the table, totals and taxes under it, and further lines without a number.
        BillFile file=read("Example Builders,,,,","Bill No: 12,,Date:,15/08/2026,","Client,Two,,,","","Sl no,Description,Unit,Quantity,Rate,Amount","1,Excavation,cum,12.345,250,3086.25","2,Shuttering,sqm,10,400,4000","Sub Total,,,,,7086.25","CGST 9%,,,,,637.76",",Grand Total,,,,7724.01");
        is(1,file.bills.size()); BillFile.Bill bill=file.bills.get(0); is("12 2026-08-15 Two 7086.25",bill.book.number+" "+bill.book.date+" "+bill.book.client+" "+total(bill)); is("",notes(bill)); is("12.345",Cobit.sum(bill.book.entries.get(0)).quantity); has("3 lines without work",file.notes.toString());
        file=read("Bill no,Date,Client,Item,Qty,Rate","1,1/4/2026,A,X,1,10",",,,Y,2,10","2,1/4/2026,A,X,1,10","1,1/4/2027,A,X,5,10","1,1/4/2026,B,X,7,10"); is(4,file.bills.size()); is("30.00 10.00 50.00 70.00",total(file.bills.get(0))+" "+total(file.bills.get(1))+" "+total(file.bills.get(2))+" "+total(file.bills.get(3)));
        // A total is never billed, wherever it says so, and if it says nothing.
        String head="Bill no,Item,Unit,Qty,Rate,Amount",x="5,X,Nos,10,5,50",y="5,Y,Nos,20,5,100";
        for(String sum:new String[]{"Total,,,,,150","Total,,,30,,150",",Total,,30,,150",",Grand Total,,,,150",",,,30,,150",",,,,,150","5,Total,,30,,150",",Total for bill 5,,30,,150"}) { file=read(head,x,y,sum); is("1 2 150.00",file.bills.size()+" "+file.bills.get(0).book.entries.size()+" "+total(file.bills.get(0))); has("1 line without work",file.notes.toString()); }
        file=read(head,x,"6,Y,Nos,20,5,100",",,,30,,150"); is("50.00 100.00",total(file.bills.get(0))+" "+total(file.bills.get(1))); is(1,read("Invoice No,Total","1,1180","Total,1180").bills.size()); is("100.00",one(head,"1,Total station survey,day,1,100,100")); is("150.00",total(read(head,x,"5,Total station survey,day,1,,100").bills.get(0)));
        // Measurements under their item, with a deduction.
        bill=read("Bill no,Item,Unit,Nos,L,B,H,Remarks,Rate","4,Plaster,sq m,,,,,,100","4,,,2,5,,3,Hall,","4,,,-1,1,,2,Door,").bills.get(0); is("1 2 2800.00",bill.book.entries.size()+" "+bill.book.entries.get(0).rows.size()+" "+total(bill)); is("Door",bill.book.entries.get(0).rows.get(1).cells[0]);
        // A column called Item that only numbers the lines.
        is("Painting",read("Bill no,Item,Description,Qty,Rate","1,1,Painting,2,10","1,2,Primer,2,10").bills.get(0).book.entries.get(0).item.name);
        // Only a total for each bill, with and without its tax.
        file=read("Invoice No,Invoice Date,Customer Name,Total Amount,CGST,SGST","A-1,01/06/2026,One,1180,90,90","A-2,02/06/2026,One,590,45,45"); is("2 1000.00 500.00",file.bills.size()+" "+total(file.bills.get(0))+" "+total(file.bills.get(1))); is("Work as per RA Bill A-1 LS",file.bills.get(0).book.entries.get(0).item.name+" "+file.bills.get(0).book.entries.get(0).item.unit); has("one line",file.notes.toString());
        is("1000.00",one("Invoice No,Taxable Value,GST Amount,Total","1,1000,180,1180")); is("1000.00",one("Invoice No,GST Amount,Total","1,180,1180")); is("1180.00",one("Invoice No,Total","1,1180")); has("Check that the amounts are without GST",read("Invoice No,Total","1,1180").notes.toString());
    }

    private static void figures() {
        String head="Bill no,Item,Unit,Qty,Rate,Amount,Date";
        is("500.00",one(head,"1,X,sq ft,10,50,500,")); is("1500.00",one(head,"1,X,,1,1500/-,,")); is("-500.00",one(head,"1,X,Nos,(10),50,,")); is("-500.00",one(head,"1,X,Nos,10,-50,,")); is("500.00",one(head,"1,X,,10 sqft,50,,"));
        is("sq ft",read(head,"1,X,,10 sqft,50,,").bills.get(0).book.entries.get(0).item.unit); is("500.00",one(head,"1,X,sq ft,10,,500,")); is("750.00",one(head,"1,X,,,,750,")); is("750.00",one(head,"1,X,Lumpsum,,,750,"));
        // Never guessed: the bill stays out, and the others do not.
        for(String bad:new String[]{"\"12,50\"","1.2E+05","abc","1.2.3","#REF!"}) has("Line 2: the quantity",one(head,"1,X,Nos,"+bad+",50,,")); has("Line 2: the rate",one(head,"1,X,Nos,1,5O,,")); has("the date “31/02/2026” cannot be read",one(head,"1,X,Nos,1,50,,31/02/2026"));
        BillFile file=read(head,"1,X,Nos,x,50,,","2,X,Nos,1,50,,"); is("false true",file.bills.get(0).wrong.isEmpty()+" "+file.bills.get(1).wrong.isEmpty());
        has("add up to ₹ 590.00. Quantity × rate comes to ₹ 500.00",notes(read(head,"1,X,Nos,10,50,590,").bills.get(0))); has("1 item has no rate",notes(read(head,"1,X,Nos,10,,,").bills.get(0)));
        BillFile.Bill odd=read(head,"1,Wiring,Point,10,50,500,").bills.get(0); is("Wiring (per Point) Nos 500.00",odd.book.entries.get(0).item.name+" "+odd.book.entries.get(0).item.unit+" "+total(odd)); has("no unit “Point”",notes(odd));
        // Sizes stay only if they come to the quantity in the file.
        String sizes="Bill no,Item,Unit,Nos,L,B,H,Qty,Rate"; Cobit.Entry entry=read(sizes,"1,Slab,sq ft,1,\"10'6\"\"\",10,,105,10").bills.get(0).book.entries.get(0); is("0 105.00",entry.item.given+" "+Cobit.sum(entry).quantity); is(false,entry.rows.get(0).cells[2].isEmpty());
        BillFile.Bill off=read(sizes,"1,Slab,sq ft,1,10,10,,95,10").bills.get(0); is("950.00  (1 × 10 × 10)",total(off)+" "+off.book.entries.get(0).rows.get(0).cells[0].replaceFirst("^"," ")); has("do not come to its quantity",notes(off)); has("sizes cannot be read",one(sizes,"1,Slab,sq ft,1,10,,,,10"));
        is("cu m",read(sizes,"1,Footing,cum,2,1.5,1.5,0.3,1.35,10").bills.get(0).book.entries.get(0).item.unit); is("1000.00",one(sizes,"1,TMT steel,kg,,,,,100,10"));
        // The same item twice is one, unless its rate differs.
        is("1 2",read(head,"1,X,Nos,1,50,,","1,x,Nos,1,50,,").bills.get(0).book.entries.size()+" "+read(head,"1,X,Nos,1,50,,","1,X,Nos,1,60,,").bills.get(0).book.entries.size());
        String less="Bill no,Item,Qty,Rate,Discount %"; is("90.00",one(less,"1,X,1,100,10")); is("90.00",one("Bill no,Item,Qty,Rate,Discount","1,X,1,100,10%")); has("discount is left out",notes(read(less,"1,X,1,100,10","1,Y,1,100,5").bills.get(0))); has("discount is left out",notes(read(less,"1,X,1,100,10","1,Y,1,100,0").bills.get(0))); has("discount is left out",notes(read("Bill no,Item,Qty,Rate,Discount","1,X,1,100,10").bills.get(0))); is("100.00",one(less,"1,X,1,100,0"));
        String type="Bill no,Type,Item,Qty,Rate"; is("only final estimate running",kind(type,"First & Final")+" "+kind(type,"Final bill")+" "+kind(type,"Quotation")+" "+kind(type,"Sale")); has("is not a bill",one(type,"1,Credit Note,X,1,5"));
    }
    private static String kind(String head,String type) { return read(head,"1,"+type+",X,1,5").bills.get(0).book.kind; }

    private static void dates() {
        String[][] all={{"05/04/2026","2026-04-05"},{"5-4-26","2026-04-05"},{"2026-04-05","2026-04-05"},{"2026-04-05T10:30:00","2026-04-05"},{"05.04.2026 10:30 AM","2026-04-05"},{"5 April 2026","2026-04-05"},{"05-Apr-26","2026-04-05"},{"Apr 5, 2026","2026-04-05"},{"5th Apr 2026","2026-04-05"},{"46117","2026-04-05"},{"31/02/2026","null"},{"5/4","null"},{"04-2026-05","null"},{"soon","null"},{"12/12/1899","null"}};
        for(String[] one:all) is(one[1],BillFile.date(one[0],false)); is("2026-05-04",BillFile.date("05/04/2026",true));
        BillFile file=read("Bill no,Date,Item,Qty,Rate","1,04/05/2026,X,1,1","2,04/25/2026,X,1,1"); is("2026-04-05 2026-04-25",file.bills.get(0).book.date+" "+file.bills.get(1).book.date); has("month first",file.notes.toString());
        file=read("Bill no,Date,Item,Qty,Rate","1,25/04/2026,X,1,1","2,04/25/2026,X,1,1"); is("2026-04-25",file.bills.get(0).book.date); has("cannot be read",file.bills.get(1).wrong); has("today",notes(read("Bill no,Item,Qty,Rate","1,X,1,1").bills.get(0)));
    }

    private static void refused() throws Exception {
        no("empty",new byte[0]); no("Excel workbook",new byte[]{'P','K',3,4,0}); no("PDF","%PDF-1.4".getBytes()); no("not a CSV",new byte[]{'a',0,0,'b',0}); no("columns of this file are not known","a,b,c","1,2,3"); no("no bills","Bill no,Item,Qty,Rate"); no("no bills","Bill no,Item,Qty,Rate",",,,"); no("never closed","Bill no,Item,Qty,Rate","1,\"X,1,1","2,Y,1,1"); no("neither","Bill no,Qty","1,5"); no("5 MB",new byte[BillFile.LARGEST+1]);
        StringBuilder many=new StringBuilder("Bill no,Date,Client,Item,Unit,Qty,Rate\n"); for(int i=0;i<15000;i++) many.append(i/10).append(",05/04/2026,Client,Item ").append(i%10).append(",sq ft,").append(i%97+1).append(",10\n"); long start=System.nanoTime(); is(1500,read(many.toString().getBytes()).bills.size()); long took=(System.nanoTime()-start)/1000000; if(took>20000) throw new AssertionError("Too slow: "+took+" ms");
        for(int i=0;i<21000;i++) many.append("1,05/04/2026,Client,X,Nos,1,1\n"); no("more than 20000 lines",many.toString().getBytes());
    }

    public static void main(String[] args) throws Exception { usual(); layouts(); figures(); dates(); refused(); System.out.println("BillFileTest: "+count+" checks passed"); }
}
