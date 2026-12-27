package local.dashboard;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.util.Log;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/**
 * Looks for the QR code of a bill with the camera. No picture is kept. It uses the older of Android's two interfaces, which
 * does all that is needed here. The same class is in both apps, so change it in both.
 */
@SuppressWarnings("deprecation")
final class ScanPage implements TextureView.SurfaceTextureListener, Camera.PreviewCallback {
    static final int ASK=22;
    private static final String HINT="Hold the camera over the QR code of a bill, at the foot of any page or at its end";
    /** The one that waits for the phone's permission. */ private static ScanPage waiting;
    private final Activity activity; private final Consumer<String> take; private final TextureView view; private final Room room; private final TextView says; private final MaterialButton light; private final Dialog page;
    private Camera camera; private int width,height; private boolean lit,done,open=true;

    /** @param take is given the text of a bill's code, whether or not it holds */
    static void show(Activity activity,Consumer<String> take) { new ScanPage(activity,take); }
    private ScanPage(Activity activity,Consumer<String> take) {
        this.activity=activity; this.take=take; LinearLayout body=new LinearLayout(activity); body.setOrientation(LinearLayout.VERTICAL); room=new Room(activity); view=new TextureView(activity); view.setSurfaceTextureListener(this); view.setContentDescription("What the camera sees"); view.setOnClickListener(v->focus()); room.addView(view,new FrameLayout.LayoutParams(-1,-1)); body.addView(room,new LinearLayout.LayoutParams(-1,0,1));
        says=Popup.text(activity,HINT,Type.BODY,Md.ON_SURFACE); says.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); says.setPadding(0,dp(8),0,dp(8)); body.addView(says,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout foot=new LinearLayout(activity); foot.setGravity(Gravity.CENTER_VERTICAL); foot.addView(Popup.button(activity,"Use copied text",Popup.TONAL,this::copied),new LinearLayout.LayoutParams(-2,dp(Md.TOUCH))); foot.addView(new View(activity),new LinearLayout.LayoutParams(0,1,1)); light=Popup.icon(activity,"ic_flash","Light",this::light); light.setVisibility(View.GONE); foot.addView(light,new LinearLayout.LayoutParams(dp(Md.TOUCH),dp(Md.TOUCH))); body.addView(foot,new LinearLayout.LayoutParams(-1,-2));
        page=Popup.page(activity,"Check a bill code",body,Popup.close("Back")); page.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); page.setOnDismissListener(gone->{ open=false; if(waiting==this) waiting=null; stop(); });
        if(!allowed()) { waiting=this; activity.requestPermissions(new String[]{Manifest.permission.CAMERA},ASK); }
    }
    private boolean allowed() { return activity.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED; }
    /** The phone's owner has said whether the camera may be used. */
    static void answered() { ScanPage page=waiting; waiting=null; if(page!=null && page.open) { if(page.allowed()) page.start(); else page.says.setText(App.NAME+" may not use the camera. Allow it in the phone's settings, or scan with another app, copy all of the text and tap Use copied text."); } }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture surface,int wide,int tall) { start(); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface,int wide,int tall) { }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) { stop(); return true; }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) { }

    private void start() {
        if(camera!=null || !open || done || !allowed() || !view.isAvailable()) return;
        try {
            int which=-1; Camera.CameraInfo info=new Camera.CameraInfo(); for(int i=0;i<Camera.getNumberOfCameras() && which<0;i++) { Camera.getCameraInfo(i,info); if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK) which=i; } if(which<0) { says.setText("This phone has no camera on its back"); return; }
            camera=Camera.open(which); camera.setDisplayOrientation((info.orientation-activity.getWindowManager().getDefaultDisplay().getRotation()*90+360)%360); Camera.Parameters how=camera.getParameters(); Camera.Size best=null;
            for(Camera.Size one:how.getSupportedPreviewSizes()) if(one.width<=1440 && (best==null || one.width*one.height>best.width*best.height)) best=one; if(best!=null) how.setPreviewSize(best.width,best.height); how.setPreviewFormat(ImageFormat.NV21);
            List<String> focus=how.getSupportedFocusModes(); for(String one:new String[]{Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE,Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO,Camera.Parameters.FOCUS_MODE_AUTO}) if(focus.contains(one)) { how.setFocusMode(one); break; }
            // Twice as near, so that a small code can be read from where the camera is still sharp.
            if(how.isZoomSupported()) { List<Integer> near=how.getZoomRatios(); int at=0; while(at<near.size()-1 && near.get(at)<200) at++; how.setZoom(at); }
            camera.setParameters(how); List<String> lights=how.getSupportedFlashModes(); light.setVisibility(lights!=null && lights.contains(Camera.Parameters.FLASH_MODE_TORCH)?View.VISIBLE:View.GONE);
            Camera.Size shown=camera.getParameters().getPreviewSize(); width=shown.width; height=shown.height; room.shape(height/(float)width); camera.setPreviewTexture(view.getSurfaceTexture()); camera.setPreviewCallbackWithBuffer(this); camera.addCallbackBuffer(new byte[width*height*3/2+16]); camera.startPreview(); says.setText(HINT); lit=false; tint();
        } catch(IOException | RuntimeException error) { Log.w(App.NAME,"Could not start the camera",error); stop(); says.setText("The camera cannot be used now"); }
    }
    private void stop() { if(camera==null) return; try { camera.setPreviewCallbackWithBuffer(null); camera.stopPreview(); } catch(RuntimeException gone) { Log.i(App.NAME,"The camera had stopped"); } camera.release(); camera=null; }

    /** One picture at a time: the next comes when this one has been looked at. */
    @Override public void onPreviewFrame(byte[] seen,Camera from) {
        int wide=width,tall=height; if(done || seen==null) return;
        new Thread(()->{
            String text=null; try { text=QrReader.read(seen,wide,tall); } catch(RuntimeException error) { Log.w(App.NAME,"Could not look for a code",error); } String found=text;
            activity.runOnUiThread(()->{ if(done || !open || camera!=from) return; if(found!=null && BillCode.like(found)) { finish(found); return; } if(found!=null) says.setText("That QR code is not of a bill"); try { from.addCallbackBuffer(seen); } catch(RuntimeException gone) { Log.i(App.NAME,"The camera had stopped"); } });
        },"bill-code").start();
    }
    private void finish(String text) { done=true; view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); page.dismiss(); take.accept(text); }
    private void copied() {
        android.content.ClipData held=activity.getSystemService(android.content.ClipboardManager.class).getPrimaryClip(); CharSequence text=held==null || held.getItemCount()==0?null:held.getItemAt(0).coerceToText(activity);
        if(text!=null && BillCode.like(text.toString())) finish(text.toString()); else says.setText("The text copied last is not all of a bill's code. Copy it from the first word to the last.");
    }
    private void focus() { if(camera!=null) try { camera.autoFocus((sharp,from)->{ }); } catch(RuntimeException refused) { Log.i(App.NAME,"The camera focuses by itself"); } }
    private void light() { if(camera==null) return; lit=!lit; try { Camera.Parameters how=camera.getParameters(); how.setFlashMode(lit?Camera.Parameters.FLASH_MODE_TORCH:Camera.Parameters.FLASH_MODE_OFF); camera.setParameters(how); } catch(RuntimeException refused) { lit=!lit; } tint(); }
    private void tint() { light.setIconTint(ColorStateList.valueOf(lit?Md.PRIMARY:Md.ON_SURFACE)); light.setContentDescription(lit?"Light, on":"Light"); }
    private int dp(float value) { return Math.round(value*activity.getResources().getDisplayMetrics().density); }

    /** Holds what the camera sees in its own proportions, as large as there is room for. */
    private static final class Room extends FrameLayout {
        private float shape=.75f;
        Room(Activity activity) { super(activity); }
        void shape(float shape) { this.shape=shape; requestLayout(); }
        @Override protected void onMeasure(int width,int height) {
            int w=MeasureSpec.getSize(width),h=MeasureSpec.getSize(height),wide=Math.min(w,Math.round(h*shape)); setMeasuredDimension(w,h); for(int i=0;i<getChildCount();i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(wide,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.round(wide/shape),MeasureSpec.EXACTLY));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b) { for(int i=0;i<getChildCount();i++) { View one=getChildAt(i); int x=(r-l-one.getMeasuredWidth())/2,y=(b-t-one.getMeasuredHeight())/2; one.layout(x,y,x+one.getMeasuredWidth(),y+one.getMeasuredHeight()); } }
    }
}
