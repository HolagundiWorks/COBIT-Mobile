package local.dashboard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads bills that another app made, from a CSV file. docs/bill-import.md has the rules. What cannot be read is never guessed: that bill is left out. */
final class BillFile {
    static final int LARGEST=5*1024*1024; private static final int ROWS=20000, HEAD=50;

    /** A bill of the file. `wrong` says why it cannot be read; empty if it can. */
    static final class Bill { final Cobit.Book book; final List<String> notes=new ArrayList<>(); String wrong=""; Bill(Cobit.Book book) { this.book=book; } }
    final List<Bill> bills=new ArrayList<>();
    /** What to know about the file as a whole. */ final Set<String> notes=new LinkedHashSet<>();

    // The columns, each with its names, the best first

    private enum Column { NUMBER, DATE, CLIENT, WORK, KIND, ITEM, UNIT, NOS, LENGTH, BREADTH, HEIGHT, QUANTITY, RATE, AMOUNT, TOTAL, TAX, TAXES, DISCOUNT, DETAIL }
    private static final Map<String,Column> NAMES=new HashMap<>(); private static final Map<String,Integer> RANK=new HashMap<>();
    private static void names(Column column,String all) { for(String one:all.split(",")) { NAMES.put(one,column); RANK.put(one,RANK.size()); } }
    static {
        names(Column.NUMBER,"bill no,bill number,ra bill no,ra bill number,ra no,invoice no,invoice number,inv no,voucher no,voucher number,vch no,estimate no,estimate number,quotation no,document no,document number,bill,invoice,ref no,reference no");
        names(Column.DATE,"bill date,invoice date,voucher date,estimate date,quotation date,document date,date,dated");
        names(Column.CLIENT,"client name,client,customer name,customer,party name,party,buyer name,buyer,bill to,billed to,name of client,name of customer");
        names(Column.WORK,"name of work,work name,work,project name,project,site name,site,job name,job");
        names(Column.KIND,"bill type,invoice type,voucher type,document type,transaction type,type,kind");
        names(Column.ITEM,"item of work,item name,name of item,item,description of work,description of item,description of items,work description,item description,item desc,item details,description,particulars,product name,product,service");
        names(Column.UNIT,"unit,units,uom,unit of measure,unit of measurement,per");
        names(Column.NOS,"nos,numbers,no of units"); names(Column.LENGTH,"length,l"); names(Column.BREADTH,"breadth,width,b,w"); names(Column.HEIGHT,"height,depth,height depth,height or depth,thickness,h,d");
        names(Column.QUANTITY,"quantity this bill,qty this bill,this bill quantity,this bill qty,current quantity,current qty,present quantity,present qty,quantity,qty,billed quantity,billed qty");
        names(Column.RATE,"rate,unit rate,rate per unit,unit price,price per unit,price unit,item price,price");
        names(Column.AMOUNT,"taxable value,taxable amount,amount before tax,amount excluding tax,amount excluding taxes,amount excl tax,amount without tax,subtotal,sub total,amount this bill,this bill amount,item total,line total,amount,value,total");
        names(Column.TOTAL,"grand total,bill amount,invoice amount,bill total,invoice total,bill value,invoice value,net amount,total amount,total value");
        names(Column.TAXES,"total tax,tax amount,total tax amount,gst amount,total gst,tax,gst"); names(Column.TAX,"cgst,sgst,igst,utgst,cess,cgst amount,sgst amount,igst amount,utgst amount,cess amount");
        names(Column.DISCOUNT,"discount percent,disc percent,discount,disc"); names(Column.DETAIL,"remarks,remark,notes,note,location,measurement,details of measurement");
    }
    private static final int BEFORE_TAX=RANK.get("sub total");

    private static String name(String cell) { return cell.toLowerCase(Locale.ROOT).replace("%"," percent ").replaceAll("[^\\p{L}\\p{N}]+"," ").replaceAll("\\b(rs|inr|rupees|in)\\b"," ").replaceAll("\\s+"," ").trim(); }
    private static String known(String cell) { if(cell.length()>60) return null; String whole=name(cell); if(NAMES.containsKey(whole)) return whole; String bare=name(cell.replaceAll("[(\\[].*?[)\\]]"," ")); return NAMES.containsKey(bare)?bare:null; }

    // Reading the file

    private static final class Line { final int at; final List<String> cells=new ArrayList<>(); Line(int at) { this.at=at; } boolean empty() { for(String one:cells) if(!one.isEmpty()) return false; return true; } }

    static String text(byte[] bytes) {
        if(bytes.length==0) throw new SiteBill.No("The file is empty."); if(bytes.length>LARGEST) throw new SiteBill.No("The file is larger than 5 MB. Export fewer bills at a time.");
        if(bytes.length>3 && (bytes[0]=='P' && bytes[1]=='K' || (bytes[0]&255)==0xD0 && (bytes[1]&255)==0xCF)) throw new SiteBill.No("This is an Excel workbook. Open it in Excel, choose Save As, and save it as CSV first.");
        if(bytes.length>3 && bytes[0]=='%' && bytes[1]=='P' && bytes[2]=='D' && bytes[3]=='F') throw new SiteBill.No("This is a PDF. Export the bills as CSV from the other app.");
        if(bytes.length>1 && (bytes[0]&255)==0xFF && (bytes[1]&255)==0xFE) return new String(bytes,2,bytes.length-2,StandardCharsets.UTF_16LE);
        if(bytes.length>1 && (bytes[0]&255)==0xFE && (bytes[1]&255)==0xFF) return new String(bytes,2,bytes.length-2,StandardCharsets.UTF_16BE);
        String text;
        try { text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString(); }
        catch(CharacterCodingException older) { text=new String(bytes,Charset.forName("windows-1252")); }
        if(text.indexOf('\0')>=0) throw new SiteBill.No("This is not a CSV file."); return text.startsWith("\uFEFF")?text.substring(1):text;
    }

    /** The lines of the file, or the first `most` of them. A quotation mark counts only at the start of a cell, as 12'6" has one too. */
    private static List<Line> lines(String text,char part,int most) {
        List<Line> lines=new ArrayList<>(); int at=0,number=1,end=text.length();
        while(at<end && lines.size()<most) {
            Line line=new Line(number); boolean more=true;
            while(more) {
                StringBuilder cell=new StringBuilder(); int from=at; while(from<end && text.charAt(from)==' ') from++;
                if(from<end && text.charAt(from)=='"') {
                    int open=number; at=from+1;
                    while(true) {
                        if(at>=end) throw new SiteBill.No("Line "+open+": a quotation mark is opened there and never closed.");
                        char c=text.charAt(at++); if(c=='"') { if(at<end && text.charAt(at)=='"') { cell.append('"'); at++; } else break; } else { if(c=='\n') number++; cell.append(c); }
                    }
                }
                while(at<end && text.charAt(at)!=part && text.charAt(at)!='\n' && text.charAt(at)!='\r') cell.append(text.charAt(at++));
                line.cells.add(cell.toString().replaceAll("[\\p{Cntrl}\\u00A0]+"," ").trim());
                more=at<end && text.charAt(at)==part; if(more) at++;
            }
            if(at<end && text.charAt(at)=='\r') at++; if(at<end && text.charAt(at)=='\n') at++; number++; lines.add(line);
        }
        return lines;
    }

    private Map<Column,Integer> columns=new HashMap<>(); private Map<Column,String> called=new HashMap<>(); private final List<Integer> parts=new ArrayList<>();
    /** Whether this line names the columns; they are remembered if it does. */
    private boolean header(Line line) {
        Map<Column,Integer> found=new HashMap<>(); Map<Column,String> names=new HashMap<>(); List<Integer> taxes=new ArrayList<>(); int spare=-1;
        for(int i=0;i<line.cells.size();i++) {
            String name=known(line.cells.get(i)); if(name==null) continue; Column column=NAMES.get(name); if(column==Column.TAX) { taxes.add(i); continue; }
            Integer other=found.get(column); if(other!=null && RANK.get(names.get(column))<=RANK.get(name)) { if(column==Column.ITEM) spare=i; continue; }
            if(other!=null && column==Column.ITEM) spare=other; found.put(column,i); names.put(column,name);
        }
        boolean figures=false; for(Column one:new Column[]{Column.QUANTITY,Column.RATE,Column.AMOUNT,Column.TOTAL,Column.NOS}) figures|=found.containsKey(one);
        if(!figures || !found.containsKey(Column.ITEM) && !found.containsKey(Column.NUMBER) || found.size()<2) return false;
        if(spare>=0) found.putIfAbsent(Column.DETAIL,spare); columns=found; called=names; parts.clear(); parts.addAll(taxes); return true;
    }
    private String cell(Line line,Column column) { Integer at=columns.get(column); return at==null || at>=line.cells.size()?"":line.cells.get(at); }

    // Reading a cell

    private static final class Wrong extends IllegalArgumentException { Wrong(String message) { super(message); } }

    /** A number as Indian and other apps write it: ₹ 1,25,000.00, (500), 1500/-. Null when blank. */
    static BigDecimal number(String cell) {
        String text=cell.replace('\u2212','-').replaceAll("(?i)₹|\\brs\\.?|\\binr\\b|\\s|/-$",""); if(text.isEmpty() || text.equals("-")) return null;
        boolean less=false; if(text.matches("\\(.*\\)")) { less=true; text=text.substring(1,text.length()-1); } if(text.startsWith("-")) { less=!less; text=text.substring(1); } else if(text.startsWith("+")) text=text.substring(1);
        // A comma only parts thousands and lakhs, so that 12,50 is not taken for 1250.
        if(text.indexOf(',')>=0) { if(!text.matches("\\d{1,3}(,\\d{2,3})*,\\d{3}(\\.\\d*)?")) throw new Wrong("“"+cell+"” is not a number"); text=text.replace(",",""); }
        if(!text.matches("\\d{1,12}(\\.\\d{0,20})?|\\.\\d{1,20}")) throw new Wrong("“"+cell+"” is not a number");
        BigDecimal value=new BigDecimal(text.endsWith(".")?text.substring(0,text.length()-1):text); return less?value.negate():value;
    }
    private BigDecimal number(Line line,Column column,String what) { try { return number(cell(line,column)); } catch(Wrong no) { throw new Wrong("Line "+line.at+": the "+what+" "+no.getMessage()+"."); } }

    private static final String MONTHS="janfebmaraprmayjunjulaugsepoctnovdec";
    /** The parts of a date: year, month and day, or null if it is none. `monthFirst` settles 04/05/2026. */
    static LocalDate date(String cell,boolean monthFirst) {
        String text=cell.trim().replaceAll("(?i)[T ]\\s*\\d{1,2}:\\d{2}.*$","").trim();
        try {
            // A day as Excel counts them.
            if(text.matches("[345]\\d{4}(\\.\\d+)?")) return LocalDate.of(1899,12,30).plusDays(Integer.parseInt(text.substring(0,5)));
            String[] all=text.split("[-/., ]+"); if(all.length!=3) return null; int[] of=new int[3]; int word=-1;
            for(int i=0;i<3;i++) { if(all[i].matches("(?i)[a-z]{3,9}")) { int at=MONTHS.indexOf(all[i].substring(0,3).toLowerCase(Locale.ROOT)); if(at<0 || at%3!=0 || word>=0) return null; word=i; of[i]=at/3+1; } else if(all[i].matches("(?i)\\d{1,4}(st|nd|rd|th)?")) of[i]=Integer.parseInt(all[i].replaceAll("\\D","")); else return null; }
            int year,month,day;
            if(all[0].matches("\\d{4}")) { year=of[0]; month=of[1]; day=of[2]; }
            else { year=of[2]; if(all[2].matches("\\d{2}")) year+=2000; else if(!all[2].matches("\\d{4}")) return null; if(word==2) return null; boolean first=word<0?monthFirst:word==0; month=first?of[0]:of[1]; day=first?of[1]:of[0]; }
            return year<1990 || year>2100?null:LocalDate.of(year,month,day);
        } catch(DateTimeException none) { return null; }
    }
    /** Whether the dates of this column are month first: one of them can be nothing else, and none can only be day first. */
    private boolean monthFirst(List<Line> lines) {
        boolean month=false; Integer at=columns.get(Column.DATE); if(at==null) return false;
        for(Line line:lines) { Matcher one=Pattern.compile("(\\d{1,2})[-/. ](\\d{1,2})[-/. ]\\d{2,4}\\b.*").matcher(cell(line,Column.DATE)); if(!one.matches()) continue; if(Integer.parseInt(one.group(1))>12) return false; month|=Integer.parseInt(one.group(2))>12; }
        return month;
    }

    /** The unit here for one of another app; null if there is none. */
    static String unit(String there) {
        switch(there.toLowerCase(Locale.ROOT).replaceAll("[.\\s_-]+","")) {
            case "nos": case "no": case "number": case "numbers": case "each": case "ea": case "pcs": case "pc": case "piece": case "pieces": case "unit": case "units": case "nosnumbers": return "Nos";
            case "rft": case "rf": case "ft": case "feet": case "foot": case "lft": case "runningfeet": case "runningfoot": return "Rft";
            case "sqft": case "sft": case "sqf": case "ft²": case "ft2": case "squarefeet": case "squarefoot": case "sqfeet": return "sq ft";
            case "cuft": case "cft": case "ft³": case "ft3": case "cubicfeet": case "cubicfoot": return "cu ft"; case "brass": return "brass";
            case "rm": case "rmt": case "rmtr": case "m": case "mtr": case "mtrs": case "meter": case "meters": case "metre": case "metres": case "runningmeter": case "runningmetre": return "Rm";
            case "sqm": case "sqmt": case "sqmtr": case "sqmtrs": case "smt": case "m²": case "m2": case "squaremeter": case "squaremetre": case "squaremeters": case "squaremetres": return "sq m";
            case "cum": case "cumt": case "cumtr": case "cbm": case "cmt": case "m³": case "m3": case "cubicmeter": case "cubicmetre": case "cubicmeters": case "cubicmetres": return "cu m";
            case "kg": case "kgs": case "kilogram": case "kilograms": return "kg"; case "mt": case "t": case "ton": case "tons": case "tonne": case "tonnes": case "metricton": case "metrictons": return "MT";
            case "bag": case "bags": return "bag"; case "set": case "sets": return "set"; case "day": case "days": case "manday": case "mandays": return "day";
            case "ls": case "lumpsum": case "lumsum": case "job": case "jobs": return "LS"; default: return null;
        }
    }
    private static String kind(String cell) {
        String name=name(cell); if(name.matches(".*\\b(credit|debit|return|purchase|payment|receipt|expense|order|challan|journal|contra)\\b.*")) throw new Wrong("“"+cell+"” is not a bill");
        return name.matches(".*\\b(estimate|quotation|quote|proforma)\\b.*")?Cobit.ESTIMATE:name.contains("first") && name.contains("final")?"only":name.contains("final")?Cobit.FINAL:"running";
    }
    private static String cut(String text,int most) { return text.length()>most?text.substring(0,most).trim():text; }

    // Making the bills

    /** A line of a bill as it stands in the file. */
    private static final class Raw { int at; String detail=""; BigDecimal nos,quantity; final String[] sizes={"","",""}; boolean sized() { return !(sizes[0]+sizes[1]+sizes[2]).isEmpty(); } }
    private static final class Making {
        final Bill bill; final String client; String date; final Map<Cobit.Entry,List<Raw>> raw=new java.util.LinkedHashMap<>(); Cobit.Entry last; BigDecimal stated=BigDecimal.ZERO; boolean all=true; int units; final Set<String> discounts=new LinkedHashSet<>(),strange=new LinkedHashSet<>();
        Making(Bill bill,String client,String date) { this.bill=bill; this.client=client; this.date=date; }
    }
    private static final Pattern SUMS=Pattern.compile("(sub |grand |net |bill |invoice )?(total|amount|payable)( .*)?|(add |less )?(output )?(cgst|sgst|igst|utgst|gst|vat|tds|cess|tax|taxes|round|rounded|rounding)( .*)?|less .*|amount words.*"),
        /** What a line that adds up others is called, even if it has a quantity. */ ADDED=Pattern.compile("(sub |grand |net |bill |invoice |page )?totals?( amount| quantity| qty| value)?( (for|of|carried|brought) .*)?|carried (over|forward).*|brought forward.*");

    /**
     * Reads the file. Bills that cannot be read are among them, with the reason.
     * @param imperial how sizes are read for items without a unit
     * @param today for a bill without a date
     */
    static BillFile read(byte[] bytes,String file,boolean imperial,LocalDate today,Supplier<String> ids) {
        String text=text(bytes); BillFile best=null; char part=','; if(text.regionMatches(true,0,"sep=",0,4)) { int end=text.indexOf('\n'); text=end<0?"":"\n"+text.substring(end+1); }
        int start=0; SiteBill.No broken=null;
        for(char one:new char[]{',',';','\t','|'}) {
            List<Line> head; try { head=lines(text,one,HEAD); } catch(SiteBill.No no) { broken=no; continue; }
            for(int i=0;i<head.size();i++) { BillFile now=new BillFile(); if(now.header(head.get(i)) && (best==null || now.columns.size()>best.columns.size())) { best=now; part=one; start=i; } }
        }
        if(best==null) { if(broken!=null) throw broken; throw new SiteBill.No("The columns of this file are not known. It needs a line with their names, such as Bill no, Date, Client, Item, Unit, Quantity, Rate."); }
        List<Line> lines=lines(text,part,ROWS+HEAD+1); if(lines.size()>ROWS+HEAD) throw new SiteBill.No("The file has more than "+ROWS+" lines. Export fewer bills at a time.");
        best.make(lines.subList(0,start),lines.get(start),lines.subList(start+1,lines.size()),file,imperial,today,ids);
        if(best.bills.isEmpty()) throw new SiteBill.No("There are no bills under the names of the columns."); return best;
    }

    /** What stands over the table, such as Bill no: 7, for bills that do not say it themselves. */
    private static Map<Column,String> over(List<Line> lines) {
        Map<Column,String> over=new HashMap<>(); Set<Column> wanted=java.util.EnumSet.of(Column.NUMBER,Column.DATE,Column.CLIENT,Column.WORK,Column.KIND);
        for(Line line:lines) for(int i=0;i<line.cells.size();i++) {
            String cell=line.cells.get(i),value=""; int colon=cell.indexOf(':'); String name=known(colon<0?cell:cell.substring(0,colon)); if(name==null || !wanted.contains(NAMES.get(name))) continue;
            if(colon>=0) value=cell.substring(colon+1).trim(); for(int next=i+1;value.isEmpty() && next<line.cells.size();next++) { value=line.cells.get(next).replaceFirst("^:\\s*",""); if(known(value.replaceFirst(":.*",""))!=null) { value=""; break; } }
            if(!value.isEmpty()) over.putIfAbsent(NAMES.get(name),value);
        }
        return over;
    }

    private void make(List<Line> before,Line header,List<Line> lines,String file,boolean imperial,LocalDate today,Supplier<String> ids) {
        Map<Column,String> over=over(before); swapped(lines); boolean monthFirst=monthFirst(lines),items=columns.containsKey(Column.ITEM),taxed=!parts.isEmpty() || columns.containsKey(Column.TAXES);
        if(monthFirst) notes.add("The dates in this file are read month first."); if(taxed) notes.add("Taxes in the file are left out. Bills here are always without them.");
        if(!items) { if(!columns.containsKey(Column.AMOUNT) && !columns.containsKey(Column.TOTAL)) throw new SiteBill.No("The file names neither the items of work nor the amounts of its bills."); notes.add("The file has no items of work, so each bill gets one line with its amount."+(byTotal() && taxed || strong()?"":" Check that the amounts are without GST.")); }
        List<Making> all=new ArrayList<>(); Making now=null; int left=0;
        for(Line line:lines) {
            if(line.empty() || line.cells.equals(header.cells)) continue;
            String name=cell(line,Column.ITEM),number=cell(line,Column.NUMBER); boolean figures=false; for(Column one:new Column[]{Column.QUANTITY,Column.RATE,Column.NOS,Column.LENGTH,Column.BREADTH,Column.HEIGHT}) figures|=!cell(line,one).isEmpty();
            // A line of totals or taxes, or one that only heads those under it.
            String said=name; if(said.isEmpty()) for(String one:line.cells) if(!one.isEmpty()) { said=one; break; }
            boolean amount=!cell(line,Column.AMOUNT).isEmpty() || !items && !cell(line,Column.TOTAL).isEmpty();
            boolean adds=cell(line,Column.RATE).isEmpty() && (ADDED.matcher(name(said)).matches() || items && name.isEmpty() && amount && sum(line,all,now));
            if(adds || !figures && (SUMS.matcher(name(said)).matches() || !amount || items && name.isEmpty())) { left++; if(!number.isEmpty() && items && !SUMS.matcher(name(number)).matches() && !ADDED.matcher(name(number)).matches()) now=of(all,line,now,over,monthFirst,file,today,ids); continue; }
            now=of(all,line,now,over,monthFirst,file,today,ids); if(!now.bill.wrong.isEmpty()) continue;
            try { add(now,line,items,figures,imperial); } catch(Wrong wrong) { now.bill.wrong=wrong.getMessage(); }
        }
        if(left>0) notes.add(left==1?"1 line without work, such as a heading, a total or a tax, is left out.":left+" lines without work, such as headings, totals and taxes, are left out.");
        for(Making one:all) { if(one.bill.wrong.isEmpty()) try { finish(one); } catch(Wrong wrong) { one.bill.wrong=wrong.getMessage(); } bills.add(one.bill); }
    }
    /** Whether the amount of a line without a name is only what the bill, or the whole file, comes to so far. */
    private boolean sum(Line line,List<Making> all,Making now) {
        BigDecimal amount,every=BigDecimal.ZERO; try { amount=number(cell(line,Column.AMOUNT)); } catch(Wrong unclear) { return false; } if(amount==null || now==null) return false; for(Making one:all) every=every.add(one.stated); return amount.compareTo(now.stated)==0 && now.bill.book.entries.size()>0 || amount.compareTo(every)==0;
    }
    /** If the column called Item only numbers the lines, the work is in the other one. */
    private void swapped(List<Line> lines) {
        if(!columns.containsKey(Column.ITEM) || !columns.containsKey(Column.DETAIL)) return; boolean some=false;
        for(Line line:lines) { String one=cell(line,Column.ITEM); if(one.isEmpty() || line.empty()) continue; if(!one.matches("[A-Za-z]?\\d{1,4}([.)/-]?[\\dA-Za-z]{0,3}){0,3}[.)]?")) { if(SUMS.matcher(name(one)).matches()) continue; return; } some=true; }
        if(some) { columns.put(Column.ITEM,columns.get(Column.DETAIL)); columns.remove(Column.DETAIL); }
    }

    /** The bill this line belongs to. */
    private Making of(List<Making> all,Line line,Making now,Map<Column,String> over,boolean monthFirst,String file,LocalDate today,Supplier<String> ids) {
        String number=cell(line,Column.NUMBER),client=cell(line,Column.CLIENT),date=cell(line,Column.DATE); if(number.isEmpty() && now!=null && (columns.containsKey(Column.NUMBER) || (client.isEmpty() || client.equalsIgnoreCase(now.client)) && (date.isEmpty() || date.equals(now.date)))) return now;
        if(number.isEmpty()) number=over.getOrDefault(Column.NUMBER,""); if(client.isEmpty()) client=over.getOrDefault(Column.CLIENT,""); if(date.isEmpty()) date=over.getOrDefault(Column.DATE,"");
        // Excel writes 12 as 12.0 at times.
        number=number.replaceFirst("^(\\d+)\\.0+$","$1");
        for(int i=all.size()-1;i>=0;i--) { Making one=all.get(i); if(one.bill.book.number.equalsIgnoreCase(cut(number,40)) && (client.isEmpty() || client.equalsIgnoreCase(one.client)) && (date.isEmpty() || date.equals(one.date))) return one; }
        Cobit.Book book=new Cobit.Book(ids.get(),0); Making made=new Making(new Bill(book),client,date); all.add(made); book.number=cut(number,40); book.client=cut(client,200); book.from=cut(file,100); book.date=today.toString();
        String work=cell(line,Column.WORK); book.work=cut(work.isEmpty()?over.getOrDefault(Column.WORK,""):work,300);
        if(date.isEmpty()) made.bill.notes.add("It has no date, so it gets today's.");
        else { LocalDate day=date(date,monthFirst); if(day==null) made.bill.wrong="Line "+line.at+": the date “"+date+"” cannot be read."; else book.date=day.toString(); }
        String kind=cell(line,Column.KIND); try { book.kind=kind(kind.isEmpty()?over.getOrDefault(Column.KIND,""):kind); } catch(Wrong wrong) { made.bill.wrong="Line "+line.at+": "+wrong.getMessage()+"."; }
        return made;
    }

    /** Whether the amount is said to be before tax, and whether the total of the bill has to serve. */
    private boolean strong() { return called.containsKey(Column.AMOUNT) && RANK.get(called.get(Column.AMOUNT))<=BEFORE_TAX; }
    private boolean byTotal() { return !columns.containsKey(Column.AMOUNT) || called.get(Column.AMOUNT).equals("total") && !columns.containsKey(Column.TOTAL); }
    private BigDecimal whole(Line line) {
        if(!byTotal()) return number(line,Column.AMOUNT,"amount"); BigDecimal total=number(line,columns.containsKey(Column.TOTAL)?Column.TOTAL:Column.AMOUNT,"total"); if(total==null) return null;
        BigDecimal tax=number(line,Column.TAXES,"tax"); if(tax!=null) return total.subtract(tax);
        for(int at:parts) if(at<line.cells.size()) try { BigDecimal one=number(line.cells.get(at)); if(one!=null) total=total.subtract(one); } catch(Wrong no) { throw new Wrong("Line "+line.at+": the tax "+no.getMessage()+"."); } return total;
    }

    private static final Pattern MEASURED=Pattern.compile("([-(]?[\\d.,]+\\)?)\\s*([A-Za-z][A-Za-z.²³23 ]*)");
    private void add(Making to,Line line,boolean items,boolean figures,boolean imperial) {
        Cobit.Book book=to.bill.book; String name=cell(line,Column.ITEM),unit=cell(line,Column.UNIT),detail=cell(line,Column.DETAIL); Raw raw=new Raw(); raw.at=line.at; raw.detail=detail;
        BigDecimal rate=number(line,Column.RATE,"rate"),amount=items?number(line,Column.AMOUNT,"amount"):whole(line); String quantity=cell(line,Column.QUANTITY); Matcher both=MEASURED.matcher(quantity);
        // Some apps write the unit behind the quantity.
        if(both.matches()) { quantity=both.group(1); if(unit.isEmpty()) unit=both.group(2).trim(); } try { raw.quantity=number(quantity); } catch(Wrong no) { throw new Wrong("Line "+line.at+": the quantity "+no.getMessage()+"."); }
        raw.nos=number(line,Column.NOS,"number"); String off=cell(line,Column.DISCOUNT); if(!off.isEmpty()) to.discounts.add(off.contains("%") || !called.get(Column.DISCOUNT).endsWith("percent")?off:off+"%");
        Column[] sides={Column.LENGTH,Column.BREADTH,Column.HEIGHT}; int sized=0; for(int i=0;i<3;i++) { raw.sizes[i]=cell(line,sides[i]).replaceAll("^(0+(\\.0+)?|-)$",""); if(!raw.sizes[i].isEmpty()) sized++; }
        if(raw.nos!=null && raw.quantity==null && sized==0) { raw.quantity=raw.nos; raw.nos=null; }
        // A further measurement of the item above.
        if(name.isEmpty() && items && rate==null && amount==null && to.last!=null) { to.raw.get(to.last).add(raw); return; }
        if(name.isEmpty()) { name=detail.isEmpty()?items?"Item without a name":"Work as per "+(book.number.isEmpty()?"the bill":Cobit.label(book)):detail; raw.detail=""; }
        if(rate!=null && rate.signum()<0) { rate=rate.negate(); if(raw.quantity!=null) raw.quantity=raw.quantity.negate(); else throw new Wrong("Line "+line.at+": a rate below nothing needs a quantity."); }
        if(rate!=null && rate.signum()==0) rate=amount!=null && amount.signum()!=0?null:rate;
        if(raw.quantity==null && sized==0 && rate==null) { if(amount==null) return; raw.quantity=BigDecimal.valueOf(amount.signum()<0?-1:1); rate=amount.abs(); unit="LS"; }
        else if(raw.quantity==null && sized==0 && amount!=null && !unit.isEmpty() && "LS".equals(unit(unit)) || !figures) raw.quantity=BigDecimal.ONE;
        // A rate that is only in the amount.
        if(rate==null && amount!=null && raw.quantity!=null && raw.quantity.signum()!=0) rate=amount.divide(raw.quantity,2,RoundingMode.HALF_UP).abs();
        String ours=unit.isEmpty()?sized==0?"Nos":(imperial?new String[]{"Rft","sq ft","cu ft"}:new String[]{"Rm","sq m","cu m"})[sized-1]:unit(unit);
        if(unit.isEmpty()) to.units++; if(ours==null) { to.strange.add(unit); name=cut(name,280)+" (per "+cut(unit,15)+")"; ours="Nos"; }
        name=cut(name,300); if(rate!=null) { rate=rate.setScale(2,RoundingMode.HALF_UP); if(rate.precision()-rate.scale()>10) throw new Wrong("Line "+line.at+": the rate is too large."); }
        // The same item twice is one with two measurements, unless its rate differs.
        String key=EstiBill.key("csv",name.toLowerCase(Locale.ROOT),ours); Cobit.Entry entry=book.entry(key); if(entry!=null && !same(entry.item.rate,rate)) { key=EstiBill.key("csv",name.toLowerCase(Locale.ROOT),ours,String.valueOf(rate)); entry=book.entry(key); }
        if(entry==null) { Cobit.Item item=new Cobit.Item(key); item.name=name; item.unit=ours; item.rate=rate; entry=new Cobit.Entry(item); book.entries.add(entry); to.raw.put(entry,new ArrayList<>()); }
        to.last=entry; if(raw.quantity!=null || sized>0) to.raw.get(entry).add(raw); if(amount==null) to.all=false; else to.stated=to.stated.add(amount);
    }
    private static boolean same(BigDecimal one,BigDecimal other) { return one==null?other==null:other!=null && one.compareTo(other)==0; }

    /** Turns the lines of each item into measurements, and says what is unusual. */
    private void finish(Making made) {
        Cobit.Book book=made.bill.book; List<String> notes=made.bill.notes; int kept=0,open=0; boolean feet=false,metres=false;
        for(Cobit.Entry entry:book.entries) {
            List<Raw> lines=made.raw.get(entry); Cobit.Item item=entry.item; boolean length=item.unit.contains("ft") || item.unit.equals("brass"),fine=false,whole=false; List<String[]> sized=new ArrayList<>();
            for(Raw raw:lines) fine|=raw.quantity!=null && raw.quantity.stripTrailingZeros().scale()>2; if(fine) item.given=3;
            for(Raw raw:lines) { String[] cells=raw.sized()?sizes(raw,item,length):null; if(cells==null) whole=true; sized.add(cells); }
            if(whole && item.given==0 && Cobit.unit(item).dimensions>0) item.given=2;
            for(int i=0;i<lines.size();i++) {
                Raw raw=lines.get(i); String[] cells=sized.get(i);
                if(cells!=null) { if(length) feet=true; else metres=true; }
                else {
                    String words=raw.detail; if(raw.sized()) { kept++; List<String> all=new ArrayList<>(); if(raw.nos!=null) all.add(raw.nos.toPlainString()); for(String one:raw.sizes) if(!one.isEmpty()) all.add(one); words=(words+" ("+String.join(" × ",all)+")").trim(); }
                    cells=new String[]{cut(words,300),raw.quantity.setScale(Math.min(3,Math.max(0,raw.quantity.stripTrailingZeros().scale())),RoundingMode.HALF_UP).toPlainString(),"","",""};
                }
                entry.rows.add(new Cobit.Row(book.id+"-"+raw.at+"-"+i,cells));
            }
            if(Cobit.sum(entry).amount==null || entry.rows.isEmpty()) open++;
        }
        if(book.entries.isEmpty()) throw new Wrong("It has no items of work."); if(feet || metres) book.imperial=feet;
        discount(made); if(made.units>0 && columns.containsKey(Column.ITEM)) notes.add("Items without a unit are in Nos, or in the unit their sizes give."); if(!made.strange.isEmpty()) notes.add("There is no unit “"+String.join("”, “",made.strange)+"”. It stands in the name of the item, which is in Nos.");
        if(kept>0) notes.add(kept==1?"The sizes of 1 measurement do not come to its quantity. The quantity stands.":"The sizes of "+kept+" measurements do not come to their quantities. The quantities stand.");
        if(open>0) notes.add(open==1?"1 item has no rate or no quantity.":open+" items have no rate or no quantity."); Cobit.Total total=Cobit.total(book);
        if(made.all && made.stated.subtract(total.gross).abs().compareTo(CENT)>=0 && made.stated.subtract(total.amount).abs().compareTo(CENT)>=0) notes.add("The amounts in the file add up to ₹ "+Cobit.money(made.stated)+". Quantity × rate comes to ₹ "+Cobit.money(total.gross)+".");
    }
    private static final BigDecimal CENT=new BigDecimal("0.01");
    /** The measurement with its sizes; null if they do not come to the quantity in the file, which then stands without them. */
    private static String[] sizes(Raw raw,Cobit.Item item,boolean imperial) {
        String[] cells={cut(raw.detail,300),raw.nos==null?"":raw.nos.stripTrailingZeros().toPlainString(),"","",""};
        try {
            for(int i=0;i<3;i++) { if(raw.sizes[i].length()>40) throw new Wrong("too long"); BigDecimal size=raw.sizes[i].isEmpty()?null:item.shape.read(item.unit,item.name,i+2,raw.sizes[i].replaceAll("[xX*]","×").replaceAll("(?i)\\s*(ft|feet|m|mtr)\\.?$",""),imperial); if(size!=null) cells[i+2]=size.toPlainString(); }
            BigDecimal comes=Cobit.quantity(cells,Cobit.unit(item)); if(raw.quantity==null || comes!=null && comes.compareTo(raw.quantity)==0) return cells;
        } catch(IllegalArgumentException | ArithmeticException no) { if(raw.quantity==null) throw new Wrong("Line "+raw.at+": the sizes cannot be read, or do not suit "+item.unit+"."); }
        return null;
    }
    /** One percentage for the whole bill is its discount. Anything else has no place here. */
    private static void discount(Making made) {
        // Nothing off one line and something off another is no discount of the whole bill.
        boolean none=made.discounts.removeIf(one->one.replaceAll("[0.,%₹\\s-]","").isEmpty()); if(made.discounts.isEmpty()) return;
        if(!none && made.discounts.size()==1) { String one=made.discounts.iterator().next(); if(one.contains("%")) try { made.bill.book.discount=Cobit.percent(one); return; } catch(IllegalArgumentException unclear) { } }
        made.bill.notes.add("Its discount is left out: a bill has one percentage for all of it. Set it in the bill.");
    }
}
