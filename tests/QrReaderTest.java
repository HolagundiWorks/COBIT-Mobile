package local.dashboard;

import java.util.Random;

/** Draws codes as a camera would see them, turned, aslant, blurred, unevenly lit and noisy, and reads them back. */
public final class QrReaderTest {
    private static final Random ANY=new Random(11);
    private static String text(int size) { StringBuilder all=new StringBuilder(); while(all.length()<size) all.append((char)(32+ANY.nextInt(95))); return all.toString(); }
    /** @param one the pixels of a module  @param turn degrees  @param lean how much smaller the far side is */
    static byte[] see(Qr code,int width,int height,double one,double turn,double lean,double blur,double noise,double shade) {
        float[] seen=new float[width*height]; double c=Math.cos(Math.toRadians(turn)),s=Math.sin(Math.toRadians(turn)),half=code.size/2d; int fine=3;
        for(int y=0;y<height;y++) for(int x=0;x<width;x++) { float sum=0; for(int j=0;j<fine;j++) for(int i=0;i<fine;i++) {
            double u=(x+(i+.5)/fine-width/2d)/one,v=(y+(j+.5)/fine-height/2d)/one,by=1+lean*(u*.6+v*.8)/half; double p=(c*u+s*v)/by+half,q=(-s*u+c*v)/by+half; int a=(int)Math.floor(p),b=(int)Math.floor(q); boolean in=a>=0 && b>=0 && a<code.size && b<code.size;
            // Lines of print around the code.
            boolean print=!in && (a<-5 || b<-5 || a>code.size+4 || b>code.size+4) && Math.floorMod(b,5)<2 && Math.floorMod(a*7+b*13,11)<6; sum+=in && code.dark(a,b) || print?35:215; } seen[y*width+x]=sum/(fine*fine); }
        int reach=(int)Math.ceil(2*blur); if(reach>0) for(int way=0;way<2;way++) { float[] out=new float[seen.length]; float[] by=new float[2*reach+1]; float all=0; for(int i=-reach;i<=reach;i++) all+=by[i+reach]=(float)Math.exp(-i*i/(2*blur*blur)); for(int y=0;y<height;y++) for(int x=0;x<width;x++) { float sum=0; for(int i=-reach;i<=reach;i++) { int a=way==0?Math.max(0,Math.min(width-1,x+i)):x,b=way==1?Math.max(0,Math.min(height-1,y+i)):y; sum+=by[i+reach]*seen[b*width+a]; } out[y*width+x]=sum/all; } seen=out; }
        byte[] light=new byte[seen.length]; for(int y=0;y<height;y++) for(int x=0;x<width;x++) light[y*width+x]=(byte)Math.max(0,Math.min(255,seen[y*width+x]*(1-shade*x/width)+ANY.nextGaussian()*noise)); return light;
    }
    public static void main(String[] none) {
        int checks=0; 
        // Every version at both levels, module by module, and with as many bytes wrong as the standard promises to mend.
        for(int version=1;version<=20;version++) for(int level=0;level<2;level++) { String text=text(Qr.raw(version)-Qr.CHECKS[level][version-1]*Qr.BLOCKS[level][version-1]-(version<10?2:3)); Qr code=level==0?Qr.of(text):Qr.small(text); if(code.size!=17+4*version) throw new AssertionError("Version "+version+" level "+level); boolean[][] dark=new boolean[code.size][code.size]; for(int y=0;y<code.size;y++) for(int x=0;x<code.size;x++) dark[y][x]=code.dark(x,y); if(!text.equals(QrReader.decode(dark,version))) throw new AssertionError("Version "+version+" level "+level+" was not read"); checks++; }
        for(int run=0;run<400;run++) { int check=new int[]{7,10,18,26,30}[run%5],size=10+ANY.nextInt(100); byte[] block=new byte[size+check],data=new byte[size]; ANY.nextBytes(data); System.arraycopy(data,0,block,0,size); System.arraycopy(Qr.checks(data,check),0,block,size,check); byte[] right=block.clone(); java.util.Set<Integer> places=new java.util.HashSet<>(); while(places.size()<check/2) places.add(ANY.nextInt(block.length)); for(int at:places) block[at]^=1+ANY.nextInt(255); if(!QrReader.mend(block,check) || !java.util.Arrays.equals(right,block)) throw new AssertionError("Not mended"); checks++; }
        int[][] kinds={{0,0},{1,0},{1,1},{0,1}}; int read=0,all=0; StringBuilder missed=new StringBuilder();
        for(int run=0;run<48;run++) { boolean small=run%2==0; String text=text(340+ANY.nextInt(25)); Qr code=small?Qr.small(text):Qr.of(text); double one=3.2+ANY.nextDouble()*4,turn=run<8?run*45:ANY.nextDouble()*360,lean=ANY.nextDouble()*.14,blur=one*(.15+ANY.nextDouble()*.2),noise=ANY.nextDouble()*9,shade=ANY.nextDouble()*.55; String got=QrReader.read(see(code,960,720,one,turn,lean,blur,noise,shade),960,720); all++; if(got!=null && !got.equals(text)) throw new AssertionError("Read wrongly"); if(got!=null) read++; else missed.append(String.format("%n  %s module %.1f px, turned %.0f, lean %.2f, blur %.1f, noise %.0f, shade %.2f",small?"L":"M",one,turn,lean,blur,noise,shade)); }
        // The camera looks many times a second, so not every picture has to do.
        if(read<all*9/10) throw new AssertionError("Read only "+read+" of "+all+missed);
        for(int i=0;i<6;i++) { byte[] blank=new byte[960*720]; ANY.nextBytes(blank); if(QrReader.read(blank,960,720)!=null) throw new AssertionError("Read noise"); }
        System.out.println("QrReaderTest passed: "+checks+" codes by module, "+read+" of "+all+" pictures"+missed);
    }
}
