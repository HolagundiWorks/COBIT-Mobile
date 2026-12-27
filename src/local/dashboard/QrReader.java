package local.dashboard;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds a QR code in a picture and reads it: those that Qr makes, which are bytes at level M or L, up to version 20.
 * It needs nothing of Android, so that it can be tested on a PC. The same class is in both apps, so change it in both.
 */
final class QrReader {
    private final int width,height; private final boolean[] ink;
    /** The middle of a corner mark and the size of a module there. */
    private static final class Corner { double x,y,size; int seen=1; Corner(double x,double y,double size) { this.x=x; this.y=y; this.size=size; } }
    private static final class Three { final Corner top,right,below; final double off; Three(Corner top,Corner right,Corner below,double off) { this.top=top; this.right=right; this.below=below; this.off=off; } }

    /** @param light the brightness of every pixel, row by row  @return the text, or null if none can be read */
    static String read(byte[] light,int width,int height) {
        // Coarse paper and even light want different neighbourhoods.
        for(int part:new int[]{16,40}) { String text=new QrReader(light,width,height,Math.max(8,Math.min(width,height)/part)).read(); if(text!=null) return text; } return null;
    }

    /** Dark is what is darker than its surroundings. */
    private QrReader(byte[] light,int width,int height,int reach) {
        this.width=width; this.height=height; ink=new boolean[width*height]; int[] sum=new int[(width+1)*(height+1)];
        for(int y=0;y<height;y++) { int row=0; for(int x=0;x<width;x++) { row+=light[y*width+x]&255; sum[(y+1)*(width+1)+x+1]=sum[y*(width+1)+x+1]+row; } }
        for(int y=0;y<height;y++) { int a=Math.max(0,y-reach),b=Math.min(height,y+reach+1); for(int x=0;x<width;x++) { int l=Math.max(0,x-reach),r=Math.min(width,x+reach+1),count=(b-a)*(r-l); int all=sum[b*(width+1)+r]-sum[a*(width+1)+r]-sum[b*(width+1)+l]+sum[a*(width+1)+l]; ink[y*width+x]=((light[y*width+x]&255)+6)*(long)count*100<all*96L; } }
    }
    private boolean ink(double x,double y) { int a=(int)Math.floor(x),b=(int)Math.floor(y); return a>=0 && b>=0 && a<width && b<height && ink[b*width+a]; }

    private String read() {
        List<Corner> corners=corners(); corners.sort((a,b)->b.seen-a.seen); if(corners.size()>12) corners=corners.subList(0,12); List<Three> all=new ArrayList<>();
        for(int i=0;i<corners.size();i++) for(int j=0;j<corners.size();j++) for(int k=j+1;k<corners.size();k++) if(i!=j && i!=k) {
            Corner top=corners.get(i),one=corners.get(j),two=corners.get(k); double most=Math.max(top.size,Math.max(one.size,two.size)),least=Math.min(top.size,Math.min(one.size,two.size)); if(most>least*1.7) continue;
            double ax=one.x-top.x,ay=one.y-top.y,bx=two.x-top.x,by=two.y-top.y,a=Math.hypot(ax,ay),b=Math.hypot(bx,by); if(Math.min(a,b)<12*least || Math.max(a,b)>Math.min(a,b)*1.6) continue;
            double lean=Math.abs(ax*bx+ay*by)/(a*b); if(lean>.45) continue; double turn=ax*by-ay*bx; all.add(new Three(top,turn>0?one:two,turn>0?two:one,lean+Math.max(a,b)/Math.min(a,b)-1+most/least-1));
        }
        all.sort((a,b)->Double.compare(a.off,b.off)); for(int i=0;i<all.size() && i<8;i++) { String text=read(all.get(i)); if(text!=null) return text; } return null;
    }

    // The corner marks: dark and light in turn, as 1 1 3 1 1

    private List<Corner> corners() {
        List<Corner> found=new ArrayList<>(); int[] run=new int[5];
        for(int y=0;y<height;y+=2) {
            Arrays.fill(run,0); boolean dark=false; int filled=0;
            for(int x=0;x<=width;x++) {
                boolean now=x<width && ink[y*width+x]; if(now==dark && x<width) { run[4]++; continue; }
                if(dark && filled>=5 && like(run)) mark(found,x-run[4]-run[3]-run[2]/2d,y,run);
                System.arraycopy(run,1,run,0,4); run[4]=1; filled++; dark=now;
            }
        }
        return found;
    }
    private static boolean like(int[] run) { return like(run[0],run[1],run[2],run[3],run[4]); }
    private static boolean like(double a,double b,double c,double d,double e) { double all=a+b+c+d+e,one=all/7,give=one*.55+.6; return all>=9 && Math.abs(a-one)<give && Math.abs(b-one)<give && Math.abs(c-3*one)<3*one*.45+.6 && Math.abs(d-one)<give && Math.abs(e-one)<give; }
    /** Looks the other way too, and then again along, so that the middle is the middle of both. */
    private void mark(List<Corner> found,double x,double y,int[] run) {
        double one=(run[0]+run[1]+run[2]+run[3]+run[4])/7d; double[] down=across(x,y,0,1,one); if(down==null) return; y=down[0]; double[] along=across(x,y,1,0,one); if(along==null) return; x=along[0]; if(down[1]>along[1]*1.8 || along[1]>down[1]*1.8) return; double size=(down[1]+along[1])/2;
        for(Corner known:found) if(Math.hypot(known.x-x,known.y-y)<3*size) { known.x=(known.x*known.seen+x)/(known.seen+1); known.y=(known.y*known.seen+y)/(known.seen+1); known.size=(known.size*known.seen+size)/(known.seen+1); known.seen++; return; }
        found.add(new Corner(x,y,size));
    }
    /** The middle and the module size of a corner mark in one direction, or null. */
    private double[] across(double x,double y,int dx,int dy,double one) {
        int a=(int)x,b=(int)y; if(!ink(a,b)) return null; int most=(int)(one*6)+4; int[] back=new int[3],on=new int[3];
        for(int way=0;way<2;way++) { int[] to=way==0?back:on; int sign=way==0?-1:1,part=0; for(int i=1;i<=3*most;i++) { int px=a+sign*i*dx,py=b+sign*i*dy; if(px<0 || py<0 || px>=width || py>=height) break; boolean dark=ink[py*width+px]; if(dark!=(part%2==0)) { part++; if(part==3) break; } if(++to[part]>most) return null; } if(to[2]==0) return null; }
        double middle=back[0]+on[0]+1; if(!like(back[2],back[1],middle,on[1],on[2])) return null; double at=(dx==1?a:b)+(on[0]-back[0])/2d+.5; return new double[]{at,(back[2]+back[1]+middle+on[1]+on[2])/7};
    }

    // From the picture to modules

    private String read(Three three) {
        double wide=Math.hypot(three.right.x-three.top.x,three.right.y-three.top.y),tall=Math.hypot(three.below.x-three.top.x,three.below.y-three.top.y);
        // A mark that lies aslant is longer along the rows of the picture than it is.
        double slant=Math.atan2(three.right.y-three.top.y,three.right.x-three.top.x),lies=Math.max(Math.abs(Math.cos(slant)),Math.abs(Math.sin(slant)));
        double size=(three.top.size*2+three.right.size+three.below.size)/4*lies; int guess=(int)Math.round(((wide+tall)/2/size+7-17)/4);
        for(int off:new int[]{0,1,-1,2,-2,3,-3}) { int version=guess+off; if(version<1 || version>20) continue; String text=read(three,version); if(text!=null) return text; } return null;
    }
    private String read(Three three,int version) {
        int n=17+4*version; double x=three.right.x+three.below.x-three.top.x,y=three.right.y+three.below.y-three.top.y; double[] flat=map(new double[]{3.5,3.5,n-3.5,3.5,3.5,n-3.5,n-3.5,n-3.5},new double[]{three.top.x,three.top.y,three.right.x,three.right.y,three.below.x,three.below.y,x,y}); if(flat==null) return null;
        // Without a fourth mark, or where it is not seen, the paper is taken to be flat to the camera.
        if(version>1) { List<double[]> fourth=fourth(flat,n); for(double[] at:fourth) { double[] map=map(new double[]{3.5,3.5,n-3.5,3.5,3.5,n-3.5,n-6.5,n-6.5},new double[]{three.top.x,three.top.y,three.right.x,three.right.y,three.below.x,three.below.y,at[0],at[1]}); if(map==null) continue; String text=decode(modules(map,n),version); if(text!=null) return text; } }
        return decode(modules(flat,n),version);
    }
    /** Where the small mark near the fourth corner may be, the likeliest first. */
    private List<double[]> fourth(double[] flat,int n) {
        double[] at=on(flat,n-6.5,n-6.5),right=on(flat,n-5.5,n-6.5),down=on(flat,n-6.5,n-5.5); double ax=right[0]-at[0],ay=right[1]-at[1],bx=down[0]-at[0],by=down[1]-at[1],one=(Math.hypot(ax,ay)+Math.hypot(bx,by))/2; List<double[]> found=new ArrayList<>(); double reach=Math.max(5,n*.3),step=Math.max(.25,.7/one);
        // Seen aslant, it is smaller or larger there than the other three make it.
        for(double v=-reach;v<=reach;v+=step) for(double u=-reach;u<=reach;u+=step) {
            double x=at[0]+u*ax+v*bx,y=at[1]+u*ay+v*by; if(!ink(x,y)) continue; int best=0;
            for(double scale:new double[]{1,.8,1.25}) { int good=0; for(int j=-2;j<=2;j++) for(int i=-2;i<=2;i++) if(ink(x+scale*(i*ax+j*bx),y+scale*(i*ay+j*by))==(Math.max(Math.abs(i),Math.abs(j))!=1)) good++; best=Math.max(best,good); }
            if(best>=22) found.add(new double[]{x,y,best-.02*Math.hypot(u,v)});
        }
        // Many places on one mark: their middle.
        List<double[]> marks=new ArrayList<>(); found.sort((p,q)->Double.compare(q[2],p[2]));
        for(double[] p:found) { boolean new1=true; for(double[] m:marks) if(Math.hypot(m[3]-p[0],m[4]-p[1])<1.2*one) { new1=false; if(p[2]>=m[5]-1) { m[0]=(m[0]*m[2]+p[0])/(m[2]+1); m[1]=(m[1]*m[2]+p[1])/(m[2]+1); m[2]++; } break; } if(new1 && marks.size()<8) marks.add(new double[]{p[0],p[1],1,p[0],p[1],p[2]}); }
        return marks;
    }
    private boolean[][] modules(double[] map,int n) {
        boolean[][] all=new boolean[n][n]; for(int row=0;row<n;row++) for(int at=0;at<n;at++) { int votes=0; for(double[] by:NEAR) { double[] p=on(map,at+.5+by[0],row+.5+by[1]); if(ink(p[0],p[1])) votes+=by[2]; } all[row][at]=votes>3; } return all;
    }
    /** The middle of a module counts most. */
    private static final double[][] NEAR={{0,0,3},{-.2,0,1},{.2,0,1},{0,-.2,1},{0,.2,1}};
    private static double[] on(double[] map,double x,double y) { double by=map[6]*x+map[7]*y+1; return new double[]{(map[0]*x+map[1]*y+map[2])/by,(map[3]*x+map[4]*y+map[5])/by}; }
    /** The perspective that takes four points to four others; null if they do not fix one. */
    private static double[] map(double[] from,double[] to) {
        double[][] rows=new double[8][9]; for(int i=0;i<4;i++) { double x=from[2*i],y=from[2*i+1],u=to[2*i],v=to[2*i+1]; rows[2*i]=new double[]{x,y,1,0,0,0,-u*x,-u*y,u}; rows[2*i+1]=new double[]{0,0,0,x,y,1,-v*x,-v*y,v}; }
        for(int c=0;c<8;c++) { int best=c; for(int r=c+1;r<8;r++) if(Math.abs(rows[r][c])>Math.abs(rows[best][c])) best=r; double[] swap=rows[c]; rows[c]=rows[best]; rows[best]=swap; if(Math.abs(rows[c][c])<1e-9) return null; for(int r=0;r<8;r++) if(r!=c) { double by=rows[r][c]/rows[c][c]; if(by!=0) for(int k=c;k<9;k++) rows[r][k]-=by*rows[c][k]; } }
        double[] map=new double[8]; for(int i=0;i<8;i++) map[i]=rows[i][8]/rows[i][i]; return map;
    }

    // From modules to text

    /** Null if too much of it is wrong. */
    static String decode(boolean[][] dark,int version) {
        int n=dark.length,one=0,two=0; for(int i=0;i<15;i++) { boolean a=i<6?dark[i][8]:i<8?dark[i+1][8]:i==8?dark[8][7]:dark[8][14-i],b=i<8?dark[8][n-1-i]:dark[n-15+i][8]; if(a) one|=1<<i; if(b) two|=1<<i; }
        int least=4,level=0,mask=0; for(int l=0;l<2;l++) for(int m=0;m<8;m++) for(int seen:new int[]{one,two}) { int off=Integer.bitCount(seen^Qr.bits(l,m)); if(off<least) { least=off; level=l; mask=m; } } if(least>3) return null;
        int all=Qr.raw(version),at=0; byte[] bytes=new byte[all]; boolean[][] fixed=Qr.fixed(version);
        for(int right=n-1;right>=1;right-=2) { if(right==6) right=5; for(int i=0;i<n;i++) for(int j=0;j<2;j++) { int x=right-j,y=(right+1&2)==0?n-1-i:i; if(!fixed[y][x] && at<8*all) { if(dark[y][x]!=Qr.masked(mask,x,y)) bytes[at>>>3]|=128>>>(at&7); at++; } } }
        int count=Qr.BLOCKS[level][version-1],check=Qr.CHECKS[level][version-1],shorts=count-all%count,each=all/count-check; byte[][] blocks=new byte[count][]; for(int i=0;i<count;i++) blocks[i]=new byte[each+(i<shorts?0:1)+check];
        at=0; for(int i=0;i<=each;i++) for(byte[] block:blocks) if(i<block.length-check) block[i]=bytes[at++]; for(int i=0;i<check;i++) for(byte[] block:blocks) block[block.length-check+i]=bytes[at++];
        byte[] data=new byte[all-count*check]; at=0; for(byte[] block:blocks) { if(!mend(block,check)) return null; System.arraycopy(block,0,data,at,block.length-check); at+=block.length-check; }
        int wide=Qr.count(version); if(bits(data,0,4)!=4) return null; int size=bits(data,4,wide); if(4+wide+8*size>8*data.length) return null; byte[] text=new byte[size]; for(int i=0;i<size;i++) text[i]=(byte)bits(data,4+wide+8*i,8); return new String(text,StandardCharsets.UTF_8);
    }
    private static int bits(byte[] from,int at,int count) { int value=0; for(int i=0;i<count;i++,at++) value=value<<1|from[at>>>3]>>>7-(at&7)&1; return value; }

    private static final int[] EXP=new int[512],LOG=new int[256]; static { int x=1; for(int i=0;i<255;i++) { EXP[i]=EXP[i+255]=x; LOG[x]=i; x=Qr.times(x,2); } }
    private static int over(int one,int by) { return one==0?0:EXP[LOG[one]+255-LOG[by]]; }
    /** Puts right up to half as many bytes as there are check bytes; false if more are wrong. */
    static boolean mend(byte[] block,int check) {
        int[] says=new int[check]; if(clean(block,says)) return true;
        // Berlekamp and Massey: the shortest rule that the remainders follow.
        int[] rule=new int[check+1],before=new int[check+1]; rule[0]=before[0]=1; int length=0,since=1,last=1;
        for(int i=0;i<check;i++) {
            int off=says[i]; for(int j=1;j<=length;j++) off^=Qr.times(rule[j],says[i-j]); if(off==0) { since++; continue; }
            int[] keep=rule.clone(); int by=over(off,last); for(int j=since;j<=check;j++) rule[j]^=Qr.times(by,before[j-since]); if(2*length<=i) { length=i+1-length; before=keep; last=off; since=1; } else since++;
        }
        if(2*length>check) return false; int found=0; int[] worth=new int[check]; for(int i=0;i<check;i++) for(int j=0;j<=length && j<=i;j++) worth[i]^=Qr.times(rule[j],says[i-j]);
        for(int i=0;i<block.length;i++) {
            int place=block.length-1-i,inverse=EXP[(255-place%255)%255],sum=0,slope=0,value=0; for(int j=length;j>=0;j--) sum=Qr.times(sum,inverse)^rule[j]; if(sum!=0) continue; found++;
            for(int j=1;j<=length;j+=2) slope^=Qr.times(rule[j],EXP[LOG[inverse]*(j-1)%255]); if(slope==0) return false; for(int j=check-1;j>=0;j--) value=Qr.times(value,inverse)^worth[j]; block[i]^=Qr.times(EXP[place%255],over(value,slope));
        }
        return found==length && clean(block,says);
    }
    private static boolean clean(byte[] block,int[] says) { boolean clean=true; for(int i=0;i<says.length;i++) { int sum=0; for(byte one:block) sum=Qr.times(sum,EXP[i])^one&255; says[i]=sum; clean&=sum==0; } return clean; }
}
