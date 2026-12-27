package local.dashboard;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** How this phone and COBIT on the PC sync: how to connect them, when they last did, and the agreements the PC has. */
final class OfficePage {
    private final CobitView view; private final Activity activity; private LinearLayout body; private Dialog page;
    private OfficePage(CobitView view) { this.view=view; activity=view.activity; }

    static void show(CobitView view) { OfficePage made=new OfficePage(view); if(Office.on(view.activity)) made.joined(); else made.how(); }

    private void how() {
        LinearLayout words=view.column(); String[][] steps={{"1. On this phone","Open Use on PC and start it. It shows an address and a code."},{"2. In COBIT on the PC","Open File, then Phone. Enter that address and code, and tap Connect."},{"3. Compare","The PC shows a fingerprint. It has to be the one under Use on PC."}};
        for(String[] step:steps) { words.addView(Popup.section(activity,step[0])); words.addView(Popup.text(activity,step[1],Type.BODY,Md.ON_SURFACE)); }
        TextView note=Popup.text(activity,"Projects and clients then go both ways, agreements come here with their rates, and your bills go to the PC when you send them. Both have to be on the same Wi-Fi.",Type.CAPTION,Md.ON_SURFACE_VARIANT); note.setPadding(0,view.dp(12),0,0); words.addView(note);
        Popup.page(activity,"COBIT on the PC",view.plainScroll(words),Popup.close("Back"),Popup.run("Use on PC",Popup.FILLED,view::usePc));
    }

    private void joined() {
        body=view.column(); fill(); page=Popup.page(activity,"COBIT on the PC",view.plainScroll(body),Popup.close("Back"),Popup.run("Disconnect",Popup.DANGER,()->Popup.confirm(activity,"Disconnect from the PC?","Nothing is deleted here or there. To sync again, enter the code of this phone on the PC.","Stay","Disconnect",()->{ Office.leave(activity); view.refresh(); })));
    }
    private void fill() {
        body.removeAllViews(); body.addView(Popup.section(activity,"Connection")); LinearLayout about=view.column(),all=view.column(); boolean open=CobitService.running()!=null;
        view.line(about,Office.pc(activity),Office.about(activity),"","",()->{}); view.line(about,"Use on PC",open?"On. Syncs by itself while COBIT is open on the PC":"Off. Start it to sync","","",()->{ page.dismiss(); view.usePc(); }); body.addView(about);
        body.addView(Popup.section(activity,"Agreements on the PC")); body.addView(all); List<Office.Agreement> agreements=Office.agreements(activity);
        for(Office.Agreement one:agreements) {
            List<Contract> here=view.store.versions(one.family); int items=one.items(),left=items-one.works().size(); List<String> has=new ArrayList<>(); has.add(one.contractor); has.add(items+(items==1?" item":" items")); has.addAll(one.bills());
            view.line(all,one.name(),String.join("  ·  ",has),here.isEmpty()?"Add":"Open",left==0?"":left+(left==1?" item has":" items have")+" a unit that only the PC can bill",()->{ boolean fresh=here.isEmpty(); if(fresh) Office.take(activity,one); page.dismiss(); view.openContract(one.id); if(fresh) Md.toast(view,"Added to Agreements. Tap New bill to measure against it."); });
        }
        if(agreements.isEmpty()) all.addView(Popup.empty(activity,"ic_contract","No agreements yet","Freeze the agreement of a project in COBIT on the PC. It comes with the next sync."));
        TextView note=Popup.text(activity,"Your own agreements come by themselves. A bill goes to the PC with its measurements and total after you tap Send to office in it, and the PC makes it an RA bill. Estimates, rate lists, material lists and agreements made here stay on this phone.",Type.CAPTION,Md.ON_SURFACE_VARIANT); note.setPadding(0,view.dp(12),0,view.dp(12)); body.addView(note);
    }
}
