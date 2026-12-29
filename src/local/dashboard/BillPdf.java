package local.dashboard;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.provider.MediaStore;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** A4 PDFs: a bill or an estimate, with the amounts first and then the measurements they come from, and the rates of a list as a quotation. */
final class BillPdf {
    private static final int WIDTH=595, HEIGHT=842, MARGIN=40, FOOT=52, SIGNATURES=188, INNER=WIDTH-2*MARGIN, INK=Tokens.GRAY_100, GREY=Tokens.GRAY_60, BLUE=CobitBrand.PRINTED;
    /** Carbon's light theme: the fill of a panel, of a table's heading and of the total. */
    private static final int PANEL=Tokens.GRAY_10, HEAD=Tokens.GRAY_20, TOTAL=Tokens.BLUE_10, /** What a correction copy changes. */ MARKED=Tokens.YELLOW_10, CORNER=3;
    private static final float[] BILL={.5f,4.6f,1.4f,.9f,1.6f,2}, MEASURES={.5f,3.1f,.8f,1.3f,1.3f,1.6f,1.4f,.9f},
        /** The same table where an item's name runs across the empty columns. */ ITEM={.5f,8.1f,1.4f,.9f}, RATES={.5f,6.6f,1.4f,2}, MATERIALS={.5f,3.6f,4.4f,1.6f}, NEEDED={.5f,5,3.2f,1.4f,1};
    private static final String TAXES="GST and other applicable taxes are not included.";

    private final PdfDocument document=new PdfDocument();
    private PdfDocument.Page page;
    private Canvas canvas;
    private int number,pages;
    /** At the top of every page after the first: whose bill it is, and which. */
    private String owner="",running="";
    private float y;
    /** Repeated at the top of every further page of a table. */
    private Runnable heading=()->{};

    /** For the contractor's own printed paper: no letterhead, and room for theirs at the top of every page. */
    private final boolean plain; private static final int LETTERHEAD=120;

    private BillPdf(boolean plain) { this.plain=plain; }

    /** The file's name when it is for printed paper. */
    static String named(String name,boolean plain) { return plain?name.replaceFirst("\\.pdf$"," for letterhead.pdf"):name; }

    static String fileName(Cobit.Book book) { return fileName(Cobit.label(book)+" "+Cobit.year(book.date).replace('–','-')+" "+book.work); }
    static String fileName(Cobit.ItemList list) { return fileName("Quotation "+list.number+" "+(list.work.isEmpty()?list.title():list.work)); }
    static String fileName(Contract contract) { return fileName(contract.label()+" "+Cobit.year(contract.date).replace('–','-')+" "+contract.get("work")); }
    static String fileName(Materials.Sheet sheet) { return fileName(sheet.label()+" "+(sheet.work.isEmpty()?sheet.trade:sheet.work)); }
    private static String fileName(String title) {
        String name=title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+"," ").replaceAll("\\s+"," ").trim();
        return (name.length()>70?name.substring(0,70).trim():name)+".pdf";
    }

    /** What to draw, for `write` and `export`. */
    static Consumer<BillPdf> of(Cobit.Book book,CobitStore store) { Map<String,String> profile=store.profile(); byte[] logo=store.logo(); Client client=book.clientId.isEmpty()?null:store.client(book.clientId); BillCode code=Cobit.estimate(book)?null:Site.code("COBIT",Cobit.codeTitle(book),Cobit.codeLines(book,Site.phone(),Site.model())); return pdf->pdf.draw(book,client,profile,logo,code); }
    static Consumer<BillPdf> of(Contract contract,CobitStore store) { Map<String,String> profile=store.profile(); byte[] logo=store.logo(); List<String> changes=store.changes(contract); return pdf->pdf.agree(contract,changes,profile,logo); }
    static Consumer<BillPdf> of(Cobit.ItemList list,CobitStore store) { Map<String,String> profile=store.profile(); byte[] logo=store.logo(); List<String> terms=store.terms(); Client client=store.client(store.clientId(list.client)); return pdf->pdf.quote(list,client,profile,logo,terms); }

    static Consumer<BillPdf> of(Materials.Sheet sheet,CobitStore store) { Map<String,String> profile=store.profile(); byte[] logo=store.logo(); Client client=sheet.clientId.isEmpty()?null:store.client(sheet.clientId); return pdf->pdf.need(sheet,client,store.materials,profile,logo); }

    static void write(Consumer<BillPdf> what,boolean plain,OutputStream out) throws IOException {
        // Drawn twice, as only then is it known how many pages there are, and whether the signature would stand alone.
        BillPdf count=count(what,plain,0);
        if(count.alone) for(int cut:count.ways) { BillPdf other=count(what,plain,cut); if(!other.alone) { count=other; break; } }
        BillPdf pdf=new BillPdf(plain); pdf.pages=count.number; pdf.cut=count.cut;
        try { what.accept(pdf); pdf.document.writeTo(out); } finally { pdf.document.close(); }
    }

    private static BillPdf count(Consumer<BillPdf> what,boolean plain,int cut) {
        BillPdf count=new BillPdf(plain); count.cut=cut;
        try { what.accept(count); } finally { count.document.close(); }
        return count;
    }

    /** Saves it in Downloads. Needs Android 10. */
    static Uri export(Context context,String name,Consumer<BillPdf> what,boolean plain) throws IOException {
        ContentResolver files=context.getContentResolver();
        ContentValues values=new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
        values.put(MediaStore.MediaColumns.MIME_TYPE,"application/pdf");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,"Download/COBIT");
        Uri uri=files.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
        if(uri==null) throw new IOException("Downloads refused the file");
        try(OutputStream out=files.openOutputStream(uri)) { write(what,plain,out); }
        catch(IOException | RuntimeException error) { files.delete(uri,null,null); throw error; }
        return uri;
    }

    static String day(String date) {
        try { return LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH)); }
        catch(RuntimeException none) { return date; }
    }

    private void draw(Cobit.Book book,Client client,Map<String,String> profile,byte[] logo,BillCode code) {
        String name=profile.get("name").isEmpty()?book.contractor:profile.get("name"),person=profile.get("person"),title=Cobit.kind(book.kind)[1]; boolean estimate=Cobit.estimate(book); String word=estimate?"Estimate":"Bill";
        owner=name; running=title+" no. "+book.number+(book.work.isEmpty()?"":"  ·  "+book.work); if(code!=null) { small=Qr.small(code.text); foot=FOOT_CODE; }
        newPage();
        letterhead(name,Cobit.letterhead(profile),CobitLogo.picture(logo));
        title(title,(Cobit.correction(book)?"Correction Copy":"")+(Cobit.locked(book)?"":(Cobit.correction(book)?", ":"")+Cobit.status(book.status)[1]));
        panel(new String[][]{{"Name of work",book.work},{"Client",Client.block(book,client)},{"As per",book.from},{"Corrects",book.of},{"Agreement",book.agreement},{"Less billed in",String.join(", ",book.earlier)}},new String[][]{{word+" no.",book.number},{word+" date",day(book.date)},{"Financial year",Cobit.year(book.date)},{"Rates as per",others(book) || book.deal.isEmpty()?book.rates:""}});
        if(!book.deal.isEmpty()) claims(book);
        if(book.deal.isEmpty() || others(book)) {
        section(estimate?"Abstract of Estimated Cost":"Abstract of Cost","");
        heading=()->row(new String[]{"Sl.","Description of work","Quantity","Unit","Rate (₹)","Amount (₹)"},BILL,true,HEAD);
        heading.run();
        for(int i=0;i<book.entries.size();i++) {
            Cobit.Entry entry=book.entries.get(i); if(entry.staged()) continue; Cobit.Sum sum=Cobit.sum(entry); Cobit.Unit unit=Cobit.unit(entry.item);
            String less=Cobit.lessBefore(entry); row(new String[]{String.valueOf(i+1),entry.item.name+(less.isEmpty()?"":"\n"+less),sum.wrong>0?"check":Cobit.figure(sum.quantity,unit),unit.name,
                entry.item.rate==null?"not set":Cobit.money(entry.item.rate),sum.amount==null?Cobit.open(book):Cobit.money(sum.amount)},BILL,false,0);
        }
        heading=()->{};
        }
        Cobit.Total total=Cobit.total(book);
        room(total.less.signum()==0?46:90); y+=8;
        if(total.less.signum()!=0) {
            sum("Total before discount","₹ "+Cobit.money(total.gross));
            sum("Less discount at "+Cobit.percent(book)+"%","− ₹ "+Cobit.money(total.less)); y+=4;
        }
        fill(TOTAL,MARGIN,y,INNER,30);
        StaticLayout words=layout((total.less.signum()!=0?"Net amount":estimate?"Estimated amount":"Total amount")+", excluding taxes",paint(10.5f,true,INK),INNER/2,false),amount=layout("₹ "+Cobit.money(total.amount),paint(14,true,INK),INNER/2-12,true);
        at(words,MARGIN+10,y+(30-words.getHeight())/2f); at(amount,MARGIN+INNER/2f+2,y+(30-amount.getHeight())/2f); y+=38;
        if(total.open>0) text(total.open+(total.open==1?" item is":" items are")+" not in this total: a rate or a measurement is missing or does not fit.",9.5f,true,Tokens.RED_60);
        text("Note: This "+(estimate?"estimate":"bill")+" is prepared at the "+(estimate?"rates listed. ":"agreed rates. ")+TAXES+(estimate?" This is not a bill.":" This is not a tax invoice."),9.5f,false,INK);
        sign(name,person);

        boolean measured=false,rounded=Cobit.rounded(book); int sealed=0; for(Cobit.Row row:Cobit.sheet(book)) if(row.mark.seal!=null) sealed++;
        for(Cobit.Entry entry:book.entries) { Cobit.Entry past=Cobit.shown(entry)?Cobit.carried(entry):null; measured|=!entry.rows.isEmpty() || past!=null; rounded|=past!=null && Cobit.unit(past.item).round!=null; }
        if(measured) {
            breakPage();
            section(estimate?"Details of Measurement":"Measurement Sheet","Lengths in "+(book.imperial?"feet and inches":"metres, thicknesses in mm"));
            if(rounded) text("Lengths are billed rounded up to the step stated with each item. Where that changes one, the size measured is given under it.",9,false,GREY);
            if(sealed>0) text("Measurements marked “On site” were GPS tagged where they were taken, and their figures are unchanged since.",9,false,GREY);
            if(Cobit.correction(book)) text("This is a correction copy of "+book.of+". What was changed, added or taken out is highlighted, with the original under it.",9,false,GREY);
            if(!book.earlier.isEmpty() && book.deal.isEmpty()) text("All work to date is measured here. What earlier bills have billed is subtracted in the abstract.",9,false,GREY); boolean kept=false; for(Cobit.Entry entry:book.entries) kept|=entry.estimate && !entry.rows.isEmpty(); if(kept) text("Items paid in stages are measured here for the final bill. This bill goes by the quantities of the agreement.",9,false,GREY); y+=4;
            Runnable head=()->row(new String[]{"Sl.","Description","Nos","Length","Breadth","Height/Depth","Quantity","Unit"},MEASURES,true,HEAD);
            head.run();
            for(int i=0;i<book.entries.size();i++) {
                Cobit.Entry entry=book.entries.get(i);
                // What an earlier bill measured is shown again where this one goes by it.
                Cobit.Entry past=Cobit.shown(entry)?Cobit.carried(entry):null; if(entry.rows.isEmpty() && past==null) continue;
                List<Cobit.Row> lines=new ArrayList<>(entry.rows); if(past!=null) lines.addAll(past.rows);
                Cobit.Unit unit=Cobit.unit(past==null?entry.item:past.item); Cobit.Sum sum=Cobit.sum(entry);
                if(y+70>HEIGHT-foot) { breakPage(); head.run(); }
                String place=String.valueOf(i+1);
                heading=head;
                row(new String[]{place,entry.item.name+(unit.round==null?"":", rounded up to the next "+(past==null?entry.item:past.item).round+"″")+(past==null?"":"\nMeasured in "+entry.in),sum.wrong>0?"check":Cobit.figure(sum.measured,unit),unit.name},ITEM,true,PANEL);
                heading=()->{ head.run(); row(new String[]{place,entry.item.name+" (continued)","",""},ITEM,true,PANEL); };
                for(Cobit.Row row:lines) {
                    Cobit.Item item=past!=null && past.rows.contains(row)?past.item:entry.item;
                    String quantity;
                    try { BigDecimal value=Cobit.quantity(row.cells,unit); quantity=value==null?"":Cobit.figure(value,unit); }
                    catch(IllegalArgumentException | ArithmeticException error) { quantity="check"; }
                    Mark mark=row.mark; List<String> says=new ArrayList<>(); if(!row.cells[0].isEmpty()) says.add(row.cells[0]);
                    if(mark.gone()) says.add("Taken out"); if(mark.change.equals(Mark.ADDED)) says.add("Added");
                    if(mark.change.equals(Mark.CHANGED)) says.add("Changed, was "+(mark.was[0].equals(row.cells[0])?"":mark.was[0]+" ")+Cobit.sizes(item,mark.was,book.imperial,false));
                    if(Cobit.grown(item,row.cells) && !mark.gone()) says.add("Measured "+Cobit.sizes(item,row.cells,book.imperial,false));
                    if(mark.seal!=null) says.add("On site "+mark.seal.about()); else if(mark.wasSeal!=null) says.add("Original on site "+mark.wasSeal.about());
                    row(new String[]{"",String.join("\n",says),row.cells[1],Cobit.billed(item,2,row.cells[2],book.imperial),Cobit.billed(item,3,row.cells[3],book.imperial),
                        Cobit.billed(item,4,row.cells[4],book.imperial),mark.gone()?"0":quantity,""},MEASURES,false,mark.change.isEmpty()?0:MARKED);
                }
            }
            heading=()->{};
        }
        if(!estimate) code(code,book);
        document.finishPage(page);
    }

    /** Whether a bill by a payment schedule has other items too. */
    private static boolean others(Cobit.Book book) { for(Cobit.Entry entry:book.entries) if(!entry.staged()) return true; return false; }
    private static final float[] CLAIMS={.5f,6.6f,1,2.3f};
    /** What a bill by a payment schedule bills: each item with its value, and under it the stages completed. */
    private void claims(Cobit.Book book) {
        section("Abstract of Stage Payments","in ₹, excluding taxes"); boolean any=false,agreed=false;
        heading=()->row(new String[]{"Sl.","Item and stage completed","Part","Amount (₹)"},CLAIMS,true,HEAD); heading.run();
        for(int i=0;i<book.entries.size();i++) {
            Cobit.Entry entry=book.entries.get(i); if(!entry.staged() || !Cobit.shown(entry)) continue; Cobit.Sum sum=Cobit.sum(entry); Cobit.Unit unit=Cobit.unit(entry.item); any=true; agreed|=entry.estimate || !sum.taken && entry.last==null; if(y+70>HEIGHT-foot) { breakPage(); heading.run(); }
            row(new String[]{String.valueOf(i+1),entry.item.name+"\n"+(sum.value==null?"The quantity or the rate is missing":Cobit.figure(sum.quantity,unit)+" "+unit.name+" at ₹ "+Cobit.money(entry.item.rate)+" = ₹ "+Cobit.money(sum.value)),"",sum.amount==null?Cobit.open(book):Cobit.money(sum.amount)},CLAIMS,true,PANEL);
            for(Cobit.Claim one:Cobit.claims(entry)) row(new String[]{"",(one.stage==null?Cobit.SETTLED:one.stage.name)+(one.change.equals(Mark.ADDED)?"\nAdded":one.change.equals(Mark.GONE)?"\nTaken out":""),one.stage==null?"":one.stage.part(),one.change.equals(Mark.GONE)?"0.00":one.amount==null?"":Cobit.money(one.amount)},CLAIMS,false,one.change.isEmpty()?0:MARKED);
            String less=Cobit.lessBefore(entry); if(!less.isEmpty()) row(new String[]{"",less,"",""},CLAIMS,false,0);
        }
        heading=()->{}; if(!any) row(new String[]{"","No stage is billed yet","",""},CLAIMS,false,0);
        if(agreed) { y+=4; text(book.kind.equals("running")?"The quantities are those of the agreement. The final bill goes by what is measured at site, and settles any difference.":"Where an item is not measured yet, its quantity is that of the agreement.",9,false,GREY); } y+=10;
    }
    /** The payment schedule of a contract: the stages, and what is due at each for every item, up to five side by side. */
    private void stages(Contract contract) {
        if(!contract.staged()) return; List<Contract.Line> lines=new ArrayList<>(); for(Contract.Line line:contract.lines) if(contract.worth(line)!=null) lines.add(line);
        y+=12; section("Payment Schedule","in ₹, excluding taxes"); String whole=Stage.all(contract.stages).stripTrailingZeros().toPlainString()+"%";
        for(int from=0;from==0 || from<lines.size();from+=5) {
            int many=Math.min(5,lines.size()-from); float[] widths=new float[2+many]; widths[0]=2.3f+(5-many)*1.85f; widths[1]=.95f; java.util.Arrays.fill(widths,2,widths.length,1.85f);
            String[] head=new String[2+many],foot=new String[2+many]; head[0]="Stage"; head[1]="Part"; foot[0]="Value"; foot[1]=whole; List<List<BigDecimal>> due=new ArrayList<>();
            for(int i=0;i<many;i++) { Contract.Line line=lines.get(from+i); BigDecimal worth=contract.worth(line); head[i+2]=line.item.name; foot[i+2]=Cobit.money(worth); due.add(Stage.split(worth,contract.stages)); }
            heading=()->row(head,widths,true,HEAD,0); heading.run();
            for(int s=0;s<contract.stages.size();s++) { String[] cells=new String[2+many]; cells[0]=contract.stages.get(s).name; cells[1]=contract.stages.get(s).part(); for(int i=0;i<many;i++) cells[i+2]=Cobit.money(due.get(i).get(s)); row(cells,widths,false,0,0); }
            row(foot,widths,true,PANEL,0); heading=()->{}; y+=8;
        }
        text("Each stage is a part of the value of the item"+(contract.discount==null?"":", less the discount")+". Running bills go by the quantities stated here, and the final bill by those measured at site. "+TAXES,9.5f,false,INK);
        if(!Stage.off(contract.stages).isEmpty()) text(Stage.off(contract.stages),9.5f,true,Tokens.RED_60);
    }

    /** At the end of a bill: its QR code, and beside it what it says. */
    private void code(BillCode code,Cobit.Book book) {
        if(code==null) { text("This bill has no security code: the phone could not sign it.",9,true,Tokens.RED_60); return; }
        Seal tag=Cobit.latest(book); int count=Cobit.measured(book),sealed=0; for(Cobit.Row row:Cobit.sheet(book)) if(row.mark.seal!=null) sealed++; String[][] says={{"Security code",""},{"GPS tag",tag==null?"none":tag.about()+", "+sealed+" of "+count+(count==1?" measurement":" measurements")+" on site"},{"Measured on",code.get("Measured")},{"Last saved",code.get("Saved")},{"Bill made on",BillCode.device("COBIT",Site.model(),code.phone)}};
        float side=CodeMark.LARGE; room(side+16); y+=16; int left=(int)side+10; CodeMark.draw(canvas,Qr.of(code.text),MARGIN,y,side); float down=y+5;
        for(String[] one:says) { StaticLayout words=layout(one[1].isEmpty()?one[0]:one[0]+"   "+one[1],paint(one[1].isEmpty()?10.5f:9,one[1].isEmpty(),INK),INNER-left,false); at(words,MARGIN+left,down); down+=words.getHeight()+3; }
        at(layout("The same code is at the foot of every page. Scan it with any phone to compare it with this bill, or in COBIT with More, Check a bill code, to test its signature.",paint(8,false,GREY),INNER-left,false),MARGIN+left,down+2);
        y+=side;
    }
    /** At the foot of every page of a bill; the foot is higher for it. */
    private Qr small; private static final int FOOT_CODE=82; private int foot=FOOT;

    /** The materials a job needs, for the client or their engineer to buy or approve. */
    private void need(Materials.Sheet sheet,Client client,Materials kinds,Map<String,String> profile,byte[] logo) {
        String name=profile.get("name"); owner=name; running=sheet.label()+(sheet.work.isEmpty()?"":"  ·  "+sheet.work);
        newPage(); letterhead(name,Cobit.letterhead(profile),CobitLogo.picture(logo)); title("Material List","");
        panel(new String[][]{{"Name of work",sheet.work},{"Client",Client.block(sheet.client,client)}},new String[][]{{"List no.",sheet.number},{"Date",day(sheet.date)},{"Trade",sheet.trade}});
        heading=()->row(new String[]{"Sl.","Material and specification","Make and model","Quantity","Unit"},NEEDED,true,HEAD,2); heading.run();
        for(int i=0;i<sheet.lines.size();i++) {
            Materials.Line one=sheet.lines.get(i); String about=one.about(),made=one.made(); List<String> makes=kinds.options(one,"Make");
            row(new String[]{String.valueOf(i+1),one.name+(about.isEmpty()?"":"\n"+about)+(one.note.isEmpty()?"":"\n"+one.note),!made.isEmpty()?made:makes.isEmpty()?"":String.join(", ",makes)+" or equal",one.quantity==null?"":Materials.figure(one.quantity),one.unit},NEEDED,false,0,2);
        }
        heading=()->{}; y+=8; text("Note: "+Materials.NOTE,9.5f,false,INK); sign(name,profile.get("person")); document.finishPage(page);
    }

    /** One of the lines that lead to the net amount. */
    private void sum(String name,String value) {
        at(layout(name,paint(10,false,INK),INNER/2,false),MARGIN+10,y); StaticLayout amount=layout(value,paint(10,false,INK),INNER/2-12,true); at(amount,MARGIN+INNER/2f+2,y); y+=amount.getHeight()+5;
    }
    private void sign(String name,String person) {
        String firm="For "+(name.isEmpty()?"____________________":name); int one=layout("A",paint(9,false,GREY),INNER,true).getHeight();
        closing(57+layout(firm,paint(10,true,INK),INNER,true).getHeight()+layout(person.isEmpty()?"A":person,paint(10,true,INK),INNER,true).getHeight()+(person.isEmpty()?0:one+1)); y+=20;
        right(firm,10); y+=34;
        right(person.isEmpty()?"Authorised signatory":person,10);
        if(!person.isEmpty()) { y-=2; put(layout("Authorised signatory",paint(9,false,GREY),INNER,true)); }
    }

    /** The rates of a list, offered to a client under the contractor's terms. */
    // Items without a rate are left out.
    private void quote(Cobit.ItemList list,Client client,Map<String,String> profile,byte[] logo,List<String> terms) {
        List<Cobit.Item> items=new ArrayList<>(list.items); items.removeIf(item->item.rate==null);
        String name=profile.get("name");
        owner=name; running="Quotation"+(list.number.isEmpty()?"":" no. "+list.number)+(list.work.isEmpty()?"":"  ·  "+list.work);
        newPage();
        letterhead(name,Cobit.letterhead(profile),CobitLogo.picture(logo));
        title("Quotation","");
        panel(new String[][]{{"Name of work",list.work},{"Client",Client.block(list.client,client)}},new String[][]{{"Quotation no.",list.number},{"Date",day(LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString())}});
        section("Schedule of Rates",list.title());
        heading=()->row(new String[]{"Sl.","Description of work","Unit","Rate (₹)"},RATES,true,HEAD);
        heading.run();
        for(int i=0;i<items.size();i++) { Cobit.Item item=items.get(i); row(new String[]{String.valueOf(i+1),item.name,item.unit,item.rate==null?"not set":Cobit.money(item.rate)},RATES,false,0); }
        heading=()->{}; y+=8;
        text("Note: "+TAXES,9.5f,false,INK);
        if(!terms.isEmpty()) {
            y+=12; section("Terms and Conditions","");
            for(int i=0;i<terms.size();i++) {
                point((i+1)+".",null,terms.get(i),layout(terms.get(i),paint(9.5f,false,INK),INNER-22,false).getHeight()+5,5);
            }
        }
        sign(name,profile.get("person"));
        document.finishPage(page);
    }

    /** A contract: the parties, the schedules of rates and materials, the terms, and room for both to sign. */
    private void agree(Contract contract,List<String> changes,Map<String,String> profile,byte[] logo) {
        String name=profile.get("name"),title=Contract.type(contract.type)[1],client=contract.get("client");
        owner=name; running=title+" no. "+contract.get("number")+" v"+contract.version+(contract.get("work").isEmpty()?"":"  ·  "+contract.get("work"));
        newPage();
        letterhead(name,Cobit.letterhead(profile),CobitLogo.picture(logo));
        title(title,contract.locked()?"":Cobit.status(contract.status)[1]);
        panel(new String[][]{{"Name of work",contract.get("work")},{"Site",contract.get("site")},{"Client",client+(contract.get("address").isEmpty()?"":"\n"+contract.get("address"))+(contract.get("registration").isEmpty()?"":"\nGSTIN / PAN "+contract.get("registration"))}},
            new String[][]{{"Contract no.",contract.get("number")},{"Project code",contract.code},{"Version",contract.version+(changes==null || changes.isEmpty()?"":", changing "+String.join(", ",changes).toLowerCase(Locale.ROOT))},{"Date",day(contract.date)},{"Time for completion",contract.get("period")},{"As per",contract.from}});
        String address=profile.get("address");
        text("This contract is made on "+day(contract.date)+" between "+(client.isEmpty()?"____________________":client)+(contract.get("address").isEmpty()?"":", "+contract.get("address"))+" (“the Client”) and "+(name.isEmpty()?"____________________":name)+(address.isEmpty()?"":", "+address)
            +" (“the Contractor”). The Contractor agrees to carry out the work named above, and the Client to pay for it, at the rates and on the terms below.",9.5f,false,INK);
        y+=10; if(!contract.lines.isEmpty()) section("Schedule of Rates","");
        boolean quantities=contract.quantities();
        heading=quantities?()->row(new String[]{"Sl.","Description of work","Quantity","Unit","Rate (₹)","Amount (₹)"},BILL,true,HEAD):()->row(new String[]{"Sl.","Description of work","Unit","Rate (₹)"},RATES,true,HEAD);
        if(!contract.lines.isEmpty()) heading.run();
        for(int i=0;i<contract.lines.size();i++) {
            Contract.Line line=contract.lines.get(i); String place=String.valueOf(i+1),rate=line.item.rate==null?"not set":Cobit.money(line.item.rate);
            if(quantities) row(new String[]{place,line.item.name,line.quantity==null?"as done":Cobit.figure(line.quantity,Cobit.unit(line.item)),line.item.unit,rate,line.amount()==null?"":Cobit.money(line.amount())},BILL,false,0);
            else row(new String[]{place,line.item.name,line.item.unit,rate},RATES,false,0);
        }
        heading=()->{}; y+=6;
        Cobit.Total total=contract.total();
        if(total!=null && total.less.signum()!=0) { room(60); sum("Total before discount","₹ "+Cobit.money(total.gross)); sum("Less discount at "+Cobit.percent(contract.discount)+"%","− ₹ "+Cobit.money(total.less)); }
        if(total!=null) { room(20); sum("Contract value for these quantities, excluding taxes","₹ "+Cobit.money(total.amount)); }
        if(contract.discount!=null) text("A discount of "+Cobit.percent(contract.discount)+"% applies to the value of the work done.",9.5f,false,INK);
        text("Note: "+TAXES,9.5f,false,INK);
        stages(contract);
        if(!contract.materials.isEmpty()) {
            y+=12; section("Schedule of Materials","");
            heading=()->row(new String[]{"Sl.","Material","Grade or specification","Supplied by"},MATERIALS,true,HEAD,3);
            heading.run();
            for(int i=0;i<contract.materials.size();i++) { Contract.Material one=contract.materials.get(i); row(new String[]{String.valueOf(i+1),one.name,one.grade,one.by()},MATERIALS,false,0,3); }
            heading=()->{};
        }
        if(!contract.clauses.isEmpty()) {
            y+=14; section("Terms of Contract","");
            for(int i=0;i<contract.clauses.size();i++) {
                Contract.Clause clause=contract.clauses.get(i);
                StaticLayout head=layout(clause.title,paint(9.5f,true,INK),INNER-22,false),words=layout(clause.text,paint(9.5f,false,INK),INNER-22,false);
                // The signatures do not stand on a page without any of the terms.
                float tall=head.getHeight()+words.getHeight()+8; point((i+1)+".",head,clause.text,i==contract.clauses.size()-1 && tall+SIGNATURES<HEIGHT/2f?tall+SIGNATURES:tall,7);
            }
        }
        closing(SIGNATURES); y+=8; text("Signed by both parties on the date above.",9.5f,false,INK); y+=8;
        String person=profile.get("person"); int half=INNER/2-20; float top=y;
        String[][] parties={{"For the Client",client,"Signature, name and date"},{"For the Contractor",name.isEmpty()?person:name+(person.isEmpty()?"":"\n"+person),"Signature, name and date"},{"Witness 1","","Signature, name and address"},{"Witness 2","","Signature, name and address"}};
        for(int i=0;i<4;i++) {
            float x=MARGIN+(i%2)*(INNER/2f+20),down=top+(i/2)*76;
            StaticLayout head=layout(parties[i][0],paint(9.5f,true,INK),half,false); at(head,x,down); if(!parties[i][1].isEmpty()) at(layout(parties[i][1],paint(9,false,GREY),half,false),x,down+head.getHeight()+1);
            Paint rule=new Paint(); rule.setColor(Tokens.GRAY_50); rule.setStrokeWidth(.6f); canvas.drawLine(x,down+54,x+half,down+54,rule); at(layout(parties[i][2],paint(8,false,GREY),half,false),x,down+56);
        }
        document.finishPage(page);
    }

    /** The contractor's logo, and beside it the name and how to reach them. */
    private void letterhead(String name,java.util.List<String> lines,Bitmap logo) {
        if(plain) return;
        float left=MARGIN,top=y,below=y;
        if(logo!=null) {
            float scale=Math.min(150f/logo.getWidth(),60f/logo.getHeight()),wide=logo.getWidth()*scale,tall=logo.getHeight()*scale;
            canvas.drawBitmap(logo,null,new RectF(left,top,left+wide,top+tall),new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG));
            left+=wide+16; below=top+tall;
        }
        int wide=(int)(WIDTH-MARGIN-left);
        java.util.List<StaticLayout> words=new java.util.ArrayList<>();
        if(!name.isEmpty()) words.add(layout(name,paint(18,true,INK),wide,false));
        for(String line:lines) words.add(layout(line,paint(9,false,GREY),wide,false));
        float tall=0; for(StaticLayout line:words) tall+=line.getHeight()+2;
        float down=Math.max(top,top+(below-top-tall)/2);
        for(StaticLayout line:words) { at(line,left,down); down+=line.getHeight()+2; }
        y=Math.max(below,down);
        if(logo!=null || !words.isEmpty()) { y+=10; line(Tokens.GRAY_30); y+=14; }
    }

    /** The note stands at the right: that it is not final yet. */
    private void title(String title,String note) {
        TextPaint paint=paint(16,true,BLUE); paint.setLetterSpacing(.04f);
        StaticLayout words=layout(title.toUpperCase(Locale.ROOT),paint,INNER*3/4,false);
        if(!note.isEmpty()) { StaticLayout more=layout(note,paint(10.5f,true,GREY),INNER/4,true); at(more,MARGIN+INNER*3/4f,y+words.getHeight()-more.getHeight()-2); }
        put(words); y+=6;
    }
    private void section(String title,String detail) {
        if(ends(70,GOOD)) breakPage(); leads=true;
        StaticLayout words=layout(title,paint(12.5f,true,INK),INNER*2/3,false); at(words,MARGIN,y);
        if(!detail.isEmpty()) { StaticLayout more=layout(detail,paint(9,false,GREY),INNER/3,true); at(more,MARGIN+INNER*2/3f,y+words.getHeight()-more.getHeight()-1); }
        y+=words.getHeight()+6;
    }

    /** What the bill is about, in two columns; those without a value are left out. */
    private void panel(String[][]... columns) {
        float[] from={MARGIN+10,MARGIN+INNER*.64f}; int[] wide={(int)(INNER*.6f)-14,(int)(INNER*.36f)-14};
        float tall=0; StaticLayout[][][] words=new StaticLayout[2][][];
        for(int c=0;c<2;c++) {
            words[c]=new StaticLayout[columns[c].length][]; float column=0;
            for(int i=0;i<columns[c].length;i++) if(!columns[c][i][1].isEmpty()) {
                words[c][i]=new StaticLayout[]{layout(columns[c][i][0],paint(8,false,GREY),wide[c],false),layout(columns[c][i][1],paint(10.5f,false,INK),wide[c],false)};
                column+=words[c][i][0].getHeight()+words[c][i][1].getHeight()+6;
            }
            tall=Math.max(tall,column);
        }
        tall+=12; fill(PANEL,MARGIN,y,INNER,tall);
        for(int c=0;c<2;c++) { float down=y+9; for(StaticLayout[] pair:words[c]) if(pair!=null) { at(pair[0],from[c],down); down+=pair[0].getHeight(); at(pair[1],from[c],down); down+=pair[1].getHeight()+6; } }
        y+=tall+16; places.clear(); leads=true;
    }

    private void fill(int color,float x,float top,float wide,float tall) {
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG); paint.setColor(color); canvas.drawRoundRect(x,top,x+wide,top+tall,CORNER,CORNER,paint);
    }
    private void at(StaticLayout text,float x,float top) { canvas.save(); canvas.translate(x,top); text.draw(canvas); canvas.restore(); }

    /** One table row, as tall as its longest cell once wrapped. The first two columns are words, the rest figures at the right. */
    private void row(String[] values,float[] widths,boolean bold,int fill) { row(values,widths,bold,fill,1); }
    /** `words` is the last column that holds words. */
    private void row(String[] values,float[] widths,boolean bold,int fill,int words) {
        float all=0; for(float part:widths) all+=part;
        StaticLayout[] cells=new StaticLayout[values.length]; float tall=0;
        for(int i=0;i<values.length;i++) {
            cells[i]=layout(values[i],paint(fill==HEAD?8.5f:9.5f,bold,INK),(int)(INNER*widths[i]/all)-8,i>words);
            tall=Math.max(tall,cells[i].getHeight());
        }
        tall=Math.min(tall+9,HEIGHT-2*MARGIN-80);
        if(ends(tall,fill==HEAD?NEVER:GOOD)) { breakPage(); heading.run(); } leads=fill==HEAD || fill==PANEL;
        if(fill!=0) fill(fill,MARGIN,y,INNER,tall);
        float x=MARGIN;
        for(int i=0;i<values.length;i++) {
            float wide=INNER*widths[i]/all;
            canvas.save(); canvas.clipRect(x,y,x+wide,y+tall); canvas.translate(x+4,y+(fill==HEAD?(tall-cells[i].getHeight())/2:4.5f)); cells[i].draw(canvas); canvas.restore();
            x+=wide;
        }
        y+=tall;
        if(fill==0) line(Tokens.GRAY_20);
    }

    private void line(int color) {
        Paint rule=new Paint(); rule.setColor(color); rule.setStrokeWidth(.6f);
        canvas.drawLine(MARGIN,y,WIDTH-MARGIN,y,rule);
    }

    private void text(String value,float size,boolean bold,int color) { put(layout(value,paint(size,bold,color),INNER,false)); }
    private void right(String value,float size) { put(layout(value,paint(size,true,INK),INNER,true)); }
    private void put(StaticLayout text) {
        room(text.getHeight());
        at(text,MARGIN,y);
        y+=text.getHeight()+3;
    }
    private void room(float tall) { if(ends(tall,NEED)) breakPage(); leads=false; }
    private void breakPage() { document.finishPage(page); newPage(); }

    /** Every page has COBIT's logo at the foot and, unless it is for printed paper, its blue edge at the top; from the second on, the running title. */
    private void newPage() {
        page=document.startPage(new PdfDocument.PageInfo.Builder(WIDTH,HEIGHT,++number).create());
        canvas=page.getCanvas(); y=plain?LETTERHEAD:MARGIN-4; places.clear(); leads=true;
        if(!plain) { Paint edge=new Paint(); edge.setColor(BLUE); canvas.drawRect(0,0,WIDTH,5,edge); }
        TextPaint small=paint(8,false,GREY);
        if(number>1) {
            float down=plain?LETTERHEAD+4:MARGIN-8,most=INNER*.36f;
            TextPaint strong=paint(8.5f,true,INK);
            if(!plain) canvas.drawText(TextUtils.ellipsize(owner,strong,most,TextUtils.TruncateAt.END).toString(),MARGIN,down,strong);
            String title=TextUtils.ellipsize(running,small,INNER-most-16,TextUtils.TruncateAt.END).toString();
            canvas.drawText(title,WIDTH-MARGIN-small.measureText(title),down,small);
            y=down+8; line(Tokens.GRAY_30); y+=16;
        }
        top=y;
        float base=this.small==null?HEIGHT-24:HEIGHT-36,keep=y,end=WIDTH-MARGIN; y=HEIGHT-foot+10; line(Tokens.GRAY_20); y=keep;
        CobitBrand.LOGO.draw(canvas,MARGIN,base,13,INK,BLUE);
        canvas.drawText("Contractor Billing Tool",MARGIN+CobitBrand.LOGO.width(13)+8,base,small);
        if(this.small!=null) { end-=CodeMark.SMALL; CodeMark.draw(canvas,this.small,end,HEIGHT-foot+13,CodeMark.SMALL); end-=6; }
        String at="Page "+number+" of "+Math.max(pages,number);
        canvas.drawText(at,end-small.measureText(at),base,small);
    }

    /** Where a page may end: before a row, a term or a section, and in need before a line of text or the total. */
    private static final int NEVER=0, NEED=1, GOOD=2, INSIDE=3;
    /** Counts the places where a page may end. `cut` is the one where it has to, so that something goes along with the signature. */
    private int steps,cut; private float top;
    /** The places on this page so far, each with its kind. */
    private final List<int[]> places=new ArrayList<>();
    /** Whether the last thing drawn leads to the next: a title, a table's heading or the top of a page. */
    private boolean leads;
    /** Whether the signature stands on a page without anything it signs, and the places to end the page earlier, the best first. */
    private boolean alone; private final List<Integer> ways=new ArrayList<>();

    /** Whether the page ends here: what comes next does not fit, or is to go along with the signature. */
    private boolean ends(float tall,int kind) {
        steps++; if(steps==cut || y+tall>HEIGHT-foot && y>top) return true;
        if(kind!=NEVER && (!leads || kind==INSIDE)) places.add(new int[]{steps,kind}); return false;
    }
    /** Before the signature: whether it still fits below what it signs. */
    private void closing(float tall) {
        if(y+tall<=HEIGHT-foot) return;
        alone=true; List<int[]> good=new ArrayList<>(),need=new ArrayList<>(); for(int[] place:places) (place[1]==NEED?need:good).add(0,place);
        // Two rows go along rather than one; of a long clause, its last lines.
        if(good.size()>1 && good.get(0)[1]==GOOD && good.get(1)[1]==GOOD) java.util.Collections.swap(good,0,1);
        for(int[] place:good) ways.add(place[0]); for(int[] place:need) ways.add(place[0]);
        breakPage();
    }
    /** A numbered clause or term. One longer than a page runs on, and the last lines of a long one can go along with the signature. */
    private void point(String number,StaticLayout head,String value,float need,float after) {
        StaticLayout words=layout(value,paint(9.5f,false,INK),INNER-22,false);
        if(ends(need,GOOD)) breakPage(); leads=false;
        at(layout(number,paint(9.5f,head!=null,INK),20,false),MARGIN,y); if(head!=null) { at(head,MARGIN+22,y); y+=head.getHeight()+1; }
        while(true) {
            int lines=words.getLineCount(),last=lines>=8 && ends(0,INSIDE)?lines-4:lines,fit=0; while(fit<last && y+words.getLineBottom(fit)<=HEIGHT-foot) fit++; fit=Math.max(fit,1);
            if(fit>=lines) break;
            at(layout(value.substring(0,words.getLineStart(fit)).replaceAll("\\s+$",""),paint(9.5f,false,INK),INNER-22,false),MARGIN+22,y);
            value=value.substring(words.getLineStart(fit)); breakPage(); words=layout(value,paint(9.5f,false,INK),INNER-22,false);
        }
        at(words,MARGIN+22,y); y+=words.getHeight()+after; leads=false;
    }

    private static StaticLayout layout(String value,TextPaint paint,int width,boolean right) {
        return StaticLayout.Builder.obtain(value,0,value.length(),paint,width).setAlignment(right?Layout.Alignment.ALIGN_OPPOSITE:Layout.Alignment.ALIGN_NORMAL).build();
    }
    private static TextPaint paint(float size,boolean bold,int color) {
        TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG|Paint.LINEAR_TEXT_FLAG);
        paint.setColor(color); paint.setTextSize(size); paint.setTypeface(Md.print(bold?700:400));
        return paint;
    }
}
