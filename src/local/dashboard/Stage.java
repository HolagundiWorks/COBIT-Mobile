package local.dashboard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** A stage of a payment schedule: the part of the value of an item, such as a floor, that is due when the stage is complete. Taxes are never in it. */
final class Stage {
    final String id; String name; BigDecimal percent;
    Stage(String id,String name,BigDecimal percent) { this.id=id; this.name=name; this.percent=percent; }
    Stage copy() { return new Stage(id,name,percent); }
    String part() { return percent.stripTrailingZeros().toPlainString()+"%"; }
    /** The advance is billed for all the items at once, and the retention is not billed with the work that is left. */
    boolean advance() { return name.toLowerCase(java.util.Locale.ROOT).contains("advance"); }
    boolean retention() { return name.toLowerCase(java.util.Locale.ROOT).contains("retention"); }

    /** It is billed only in the final bill, as it is kept back until the work is measured. */
    boolean last() { return name.toLowerCase(java.util.Locale.ROOT).contains("final measurement"); }

    /** The stages usual for the civil structure of a building with material, floor by floor. Only a new contract, or one that has none, takes them. */
    private static final String[][] USUAL={{"Advance, on signing","10"},{"Foundation, up to plinth slab","25"},{"Completion of slab","35"},{"Brickwork","10"},{"Internal plaster","7.5"},{"External plaster","5"},{"Completion and final measurement","2.5"},{"Retention, after the defects liability period","5"}};
    static List<Stage> usual(java.util.function.Supplier<String> ids) { List<Stage> all=new ArrayList<>(); for(String[] one:USUAL) all.add(new Stage(ids.get(),one[0],new BigDecimal(one[1]))); return all; }
    static List<Stage> copy(List<Stage> from) { List<Stage> all=new ArrayList<>(); for(Stage one:from) all.add(one.copy()); return all; }

    /** A typed part of the value. */
    static BigDecimal percent(String typed) {
        String text=typed.replaceAll("[%\\s]","");
        if(!text.matches("\\d{1,3}(\\.\\d{0,2})?|\\.\\d{1,2}")) throw new IllegalArgumentException("A stage needs a percentage, such as 35 or 7.5");
        BigDecimal value=new BigDecimal(text.endsWith(".")?text.substring(0,text.length()-1):text);
        if(value.signum()==0 || value.compareTo(HUNDRED)>0) throw new IllegalArgumentException("A stage is more than 0 and at most 100 percent");
        return value;
    }
    private static final BigDecimal HUNDRED=new BigDecimal(100);
    static BigDecimal all(List<Stage> plan) { BigDecimal all=BigDecimal.ZERO; for(Stage one:plan) all=all.add(one.percent); return all; }
    /** Why the stages do not make up the whole value; empty if they do, or if there are none. */
    static String off(List<Stage> plan) { return plan.isEmpty() || all(plan).compareTo(HUNDRED)==0?"":"The stages add up to "+all(plan).stripTrailingZeros().toPlainString()+"%, not 100%."; }
    static Stage of(List<Stage> plan,String id) { for(Stage one:plan) if(one.id.equals(id)) return one; return null; }

    static BigDecimal part(BigDecimal value,BigDecimal percent) { return value.multiply(percent).divide(HUNDRED,2,RoundingMode.HALF_UP); }
    /** What is due at each stage. Paise lost in rounding are settled as they arise, so that whole stages make up the whole value. */
    static List<BigDecimal> split(BigDecimal value,List<Stage> plan) {
        List<BigDecimal> due=new ArrayList<>(); BigDecimal to=BigDecimal.ZERO,before=part(value,to);
        for(Stage one:plan) { to=to.add(one.percent); BigDecimal now=part(value,to); due.add(now.subtract(before)); before=now; }
        return due;
    }
}
