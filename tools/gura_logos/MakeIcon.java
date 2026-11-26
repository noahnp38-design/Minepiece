import java.awt.*; import java.awt.geom.*; import java.awt.image.BufferedImage; import javax.imageio.ImageIO; import java.io.File; import java.util.ArrayDeque;
/** Icône 64x64 depuis une image à damier "incrusté" : fond retiré (remplissage depuis les bords), art réduit sur fond bleu nuit + cadre doré. */
public class MakeIcon { public static void main(String[] a) throws Exception {
 BufferedImage im=ImageIO.read(new File(a[0])); int W=im.getWidth(),H=im.getHeight();
 boolean[] bg=new boolean[W*H]; ArrayDeque<int[]> q=new ArrayDeque<>();
 for(int x=0;x<W;x++){q.add(new int[]{x,0});q.add(new int[]{x,H-1});} for(int y=0;y<H;y++){q.add(new int[]{0,y});q.add(new int[]{W-1,y});}
 while(!q.isEmpty()){int[] p=q.poll(); int x=p[0],y=p[1]; if(x<0||y<0||x>=W||y>=H||bg[y*W+x])continue; int c=im.getRGB(x,y); int r=(c>>16)&255,g=(c>>8)&255,b=c&255;
  boolean clear=((c>>>24)<40); if(!clear && (Math.max(Math.abs(r-g),Math.abs(g-b))>5 || Math.min(r,Math.min(g,b))<218)) continue; bg[y*W+x]=true; q.add(new int[]{x+1,y});q.add(new int[]{x-1,y});q.add(new int[]{x,y+1});q.add(new int[]{x,y-1});}
 // réduction par moyenne de surface (alpha pondéré) vers N x N
 int N=58; BufferedImage art=new BufferedImage(N,N,BufferedImage.TYPE_INT_ARGB); double s=(double)W/N;
 for(int oy=0;oy<N;oy++)for(int ox=0;ox<N;ox++){double sr=0,sg=0,sb=0,sa=0;int n=0; for(int y=(int)(oy*s);y<(int)((oy+1)*s);y++)for(int x=(int)(ox*s);x<(int)((ox+1)*s);x++){n++; int c=im.getRGB(x,y); if(bg[y*W+x] || (c>>>24)<40)continue; sr+=(c>>16)&255;sg+=(c>>8)&255;sb+=c&255;sa++;}
  int al=(int)Math.round(255*sa/n); if(sa>0) art.setRGB(ox,oy,al<<24|((int)(sr/sa))<<16|((int)(sg/sa))<<8|(int)(sb/sa)); }
 BufferedImage o=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB); Graphics2D g=o.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
 g.setPaint(new RadialGradientPaint(new Point2D.Double(32,30),40,new float[]{0f,1f},new Color[]{new Color(0x2F5FA8),new Color(0x0D1F46)})); g.fillRect(0,0,64,64);
 g.drawImage(art,3,3,null);
 g.setStroke(new BasicStroke(3f)); g.setColor(new Color(0x8A6418)); g.drawRect(1,1,61,61); g.setStroke(new BasicStroke(1.5f)); g.setColor(new Color(0xE8C25A)); g.drawRect(2,2,59,59);
 g.setColor(new Color(255,240,190,160)); g.drawLine(3,3,60,3); g.drawLine(3,3,3,60); g.dispose();
 ImageIO.write(o,"png",new File(a[1])); ImageIO.write(art,"png",new File(a[1]+".art.png")); }}
