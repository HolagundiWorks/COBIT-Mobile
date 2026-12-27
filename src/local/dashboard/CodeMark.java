package local.dashboard;

import android.graphics.Canvas;
import android.graphics.Paint;

/** Draws a QR code in a PDF. The same class is in both apps, so change it in both. */
final class CodeMark {
    /** In points: the one at the end of a bill, and the one at the foot of every page, which takes a quarter of the space. */
    static final int LARGE=112, SMALL=LARGE/2;
    private CodeMark() { }
    /** Within a square of this side, with the standard's quiet zone of four modules around it. */
    static void draw(Canvas canvas,Qr qr,float x,float y,float side) {
        Paint ink=new Paint(); ink.setColor(Tokens.GRAY_100); float cell=side/(qr.size+8);
        // Each run reaches a little into the next row, so that no seam shows.
        for(int row=0;row<qr.size;row++) for(int at=0;at<qr.size;at++) if(qr.dark(at,row)) { int from=at; while(at+1<qr.size && qr.dark(at+1,row)) at++; float left=x+(from+4)*cell,top=y+(row+4)*cell; canvas.drawRect(left,top,left+(at+1-from)*cell,top+cell*1.03f,ink); }
    }
}
