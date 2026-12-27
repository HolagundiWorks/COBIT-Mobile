package local.dashboard;

import java.math.BigDecimal;
import java.util.Arrays;

/** What COBIT on the PC gets for a measurement comes to the same quantity as here. */
public final class EstiBillTest {
    private static void same(String what,Object is,Object should) { if(!should.equals(is)) throw new AssertionError(what+": "+is+", not "+should); }
    private static void row(String what,String template,int sizes,String[] cells,String... should) { same(what,Arrays.asList(EstiBill.row(template,sizes,cells)),Arrays.asList(should)); }
    public static void main(String[] none) {
        row("counted","count",0,new String[]{"Doors","4","","",""},"","4","","",""); row("one if no count","length",1,new String[]{"","","3.5","",""},"","1","3.5","","");
        row("less by its count","wall",2,new String[]{"Window","\u22122","1.2","","1.5"},"1","2","1.2","1.5",""); row("less by a size","floor",2,new String[]{"","1","-2","3",""},"1","1","2","3","");
        row("twice less is more","floor",2,new String[]{"","\u22121","-2","3",""},"","1","2","3",""); row("steel by its bar","steel",2,new String[]{"","10","6","0.012",""},"","10","6","0.888888888889",""); row("weighed","steel",2,new String[]{"","250","","",""},"","1","1","250","");
        same("nothing",EstiBill.row("wall",2,new String[]{"Only words","","","",""})==null,true);
        for(String[] cells:new String[][]{{"","1","2","",""},{"","1","2","3","4"},{"","1","","",""}}) try { EstiBill.row("wall",2,cells); throw new AssertionError("takes "+Arrays.toString(cells)); } catch(IllegalArgumentException right) { }
        same("amount",EstiBill.amount(new BigDecimal("12.35"),"100.50"),new BigDecimal("1241.18")); same("no rate",EstiBill.amount(BigDecimal.TEN,""),BigDecimal.ZERO);
        for(String[] one:new String[][]{{"m³","cu m"},{"CUM","cu m"},{"ft²","sq ft"},{"sqft","sq ft"},{"each","Nos"},{"m","Rm"},{"t","MT"},{"kg","kg"}}) { same(one[0],EstiBill.unit(one[0]),one[1]); }
        same("in the office",EstiBill.unit("100 kg")==null,true); same("key",EstiBill.key("a").length(),24); if(EstiBill.key("ab","c").equals(EstiBill.key("a","bc"))) throw new AssertionError("parts run together");
        // One side changed it, or the other, or both; then what was sent without an answer, and what was never sent.
        same("closed here, only a reply there",EstiBill.merged("Closed","Open",Arrays.asList("Open")),"Closed"); same("closed there",EstiBill.merged("Open","Closed",Arrays.asList("Open")),"Closed"); same("both moved it",EstiBill.merged("Doing","Done",Arrays.asList("To do")),"Done");
        same("reopened after a lost answer",EstiBill.merged("Open","Closed",Arrays.asList("Open","Closed")),"Open"); same("not known before",EstiBill.merged("Open","Closed",Arrays.asList()),"Closed");
        same("reply taken back",EstiBill.written("Monday","",Arrays.asList("Monday")),""); same("written here since",EstiBill.written("Use M25","",Arrays.asList("")),"Use M25"); same("written here over one taken back",EstiBill.written("Use M25","",Arrays.asList("Monday")),"Use M25"); same("new reply",EstiBill.written("","Monday",Arrays.asList("")),"Monday"); same("no reply known",EstiBill.written("Use M25","",Arrays.asList()),"Use M25");
        // What the office refused goes again.
        same("taken",EstiBill.again(false,"a",false,"a"),false); same("the office changed it meanwhile",EstiBill.again(false,"a",false,"b"),true); same("deleted there",EstiBill.again(false,"a",true,"a"),true); same("deletion taken",EstiBill.again(true,"a",true,"a"),false); same("answered while deleted here",EstiBill.again(true,"a",false,"b"),true); same("deletion refused",EstiBill.again(true,"a",false,"a"),true);
        System.out.println("Bills for the office: all well");
    }
}
