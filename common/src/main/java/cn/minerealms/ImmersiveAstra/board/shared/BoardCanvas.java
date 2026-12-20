package cn.minerealms.ImmersiveAstra.board.shared;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** One raster per board, shared by all tiles. Local textures only. */
public final class BoardCanvas implements AutoCloseable {
    private DynamicTexture texture;
    public ResourceLocation image;
    public int width,height;
    private final Map<String,BufferedImage> icons = new HashMap<>();
    private final Map<String,ArrayDeque<Long>> history = new HashMap<>();
    private CompoundTag live = new CompoundTag();
    private boolean dirty = true;
    private long lastSample;

    public void dirty() { dirty=true; }

    public void update(CompoundTag samples) {
        if (!live.equals(samples)) { live=samples; dirty=true; }
        history.keySet().retainAll(samples.getAllKeys());
        long now=net.minecraft.Util.getMillis();
        if (now-lastSample<850) return;
        lastSample=now;
        for (var k : history.keySet()) {
            var line=history.get(k);
            if (line.size()>=60) line.removeFirst();
            line.addLast(live.getCompound(k).getLong("v"));
            dirty=true;
        }
    }

    public static int density(CompoundTag doc,int w,int h) {
        int d=doc.getInt("dpi");
        while (d>64 && (Math.max(w,h)*d>4096 || w*h*d*d>4194304)) d/=2;
        return Math.max(64,d);
    }

    public void render(CompoundTag doc,int columns,int rows,int cap) {
        int d=Math.min(cap,density(doc,columns,rows));
        int w=columns*d,h=rows*d;
        if (w!=width || h!=height) {
            release();
            width=w;
            height=h;
            dirty=true;
        }
        if (!dirty) return;
        BufferedImage raster=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=raster.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0xf5f8f6));
        g.fillRect(0,0,w,h);
        g.setColor(new Color(0xdce6e5));
        int step=Math.max(12,d/8);
        for (int i=step/2;i<w;i+=step) for (int j=step/2;j<h;j+=step) g.fillRect(i,j,1,1);
        float stroke=Math.max(1.2f,Math.min(10,Math.min(w,h)/150f));
        g.setStroke(new BasicStroke(stroke,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        for (Tag tag : Drawing.items(doc)) {
            var e=(CompoundTag)tag;
            String value=e.getString("value"),type=e.getString("type");
            int x=px(e,"x",w),y=px(e,"y",h),a=Math.max(1,px(e,"w",w)),b=Math.max(1,px(e,"h",h));
            g.setColor(new Color(e.getInt("color")));
            switch (type) {
                case "text","formula" -> Formula.draw(g,value,x,y,a,b,type.equals("formula"));
                case "box" -> g.drawRect(x,y,a,b);
                case "ellipse" -> g.drawOval(x,y,a,b);
                case "diamond" -> g.drawPolygon(new int[]{x,x+a/2,x+a,x+a/2},new int[]{y+b/2,y,y+b/2,y+b},4);
                case "line","arrow" -> {
                    int sx=e.getBoolean("reverse") ? x+a : x;
                    int sy=e.getBoolean("up") ? y+b : y;
                    arrow(g,sx,sy,2*x+a-sx,2*y+b-sy,type.equals("arrow"),stroke);
                }
                case "link" -> {
                    var from=Drawing.find(doc,e.getInt("a"));
                    var to=Drawing.find(doc,e.getInt("b"));
                    if (from==null || to==null) break;
                    int[] p=edge(from,to,w,h),q=edge(to,from,w,h);
                    arrow(g,p[0],p[1],q[0],q[1],true,stroke);
                }
                case "pen" -> {
                    var path=new Path2D.Float();
                    int[] points=e.getIntArray("path");
                    for (int i=0;i+1<points.length;i+=2) {
                        float u=x+points[i]*a/10000f,v=y+points[i+1]*b/10000f;
                        if (i==0) path.moveTo(u,v); else path.lineTo(u,v);
                    }
                    g.draw(path);
                }
                case "block" -> {
                    if (icons.size()>96) icons.clear();
                    var sprite=icons.computeIfAbsent(value,BoardCanvas::icon);
                    if (sprite==null) Formula.draw(g,"?",x,y,a,b,false);
                    else g.drawImage(sprite,x,y,a,b,null);
                }
                case "meter","chart" -> {
                    g.drawRoundRect(x,y,a,b,6,6);
                    if (!live.contains(value)) {
                        Formula.draw(g,"—",x+a/12,y,a*5/6,b,false);
                        break;
                    }
                    var s=live.getCompound(value);
                    Formula.draw(g,label(value,s),x+a/20,y+b/16,a*9/10,b/3,false);
                    if (type.equals("chart")) graph(g,value,x+a/20,y+b/2,a*9/10,b*2/5,s.getLong("v"));
                    else Formula.draw(g,Long.toString(s.getLong("v")),x+a/20,y+b*2/5,a*9/10,b/2,false);
                }
            }
        }
        g.dispose();
        if (texture==null) {
            texture=new DynamicTexture(w,h,false);
            image=Minecraft.getInstance().getTextureManager().register("ia_whiteboard",texture);
        }
        var pixels=texture.getPixels();
        int[] data=((java.awt.image.DataBufferInt)raster.getRaster().getDataBuffer()).getData();
        for (int y=0,i=0;y<h;y++) for (int x=0;x<w;x++,i++) {
            int rgb=data[i];
            pixels.setPixelRGBA(x,y,0xff000000 | (rgb&255)<<16 | rgb&0xff00 | (rgb>>16)&255);
        }
        texture.upload();
        dirty=false;
    }

    public static String label(String key,CompoundTag sample) {
        return sample.getString("name")+" · "+Component.translatable("ia.board."+key.split(":")[0]).getString();
    }

    private void graph(Graphics2D g,String key,int x,int y,int w,int h,long initial) {
        var samples=history.computeIfAbsent(key,k->new ArrayDeque<>());
        if (samples.isEmpty()) samples.add(initial);
        double lo=Collections.min(samples),span=Math.max(1,Collections.max(samples)-lo);
        int i=0,prev=x,py=y;
        for (long v:samples) {
            int u=x+i*w/59,z=y+h-(int)((v-lo)*h/span);
            if (i>0) g.drawLine(prev,py,u,z);
            else g.fillOval(u-1,z-1,3,3);
            i++;
            prev=u;
            py=z;
        }
    }

    private static int px(CompoundTag e,String k,int scale) { return e.getInt(k)*scale/10000; }

    private static int[] edge(CompoundTag a,CompoundTag b,int w,int h) {
        int dx=px(a,"w",w)/2,dy=px(a,"h",h)/2;
        int x=px(a,"x",w)+dx,y=px(a,"y",h)+dy;
        int u=px(b,"x",w)+px(b,"w",w)/2-x,v=px(b,"y",h)+px(b,"h",h)/2-y;
        double k=Math.max(1,Math.max(Math.abs(u)/(double)Math.max(1,dx),Math.abs(v)/(double)Math.max(1,dy)));
        return new int[]{x+(int)(u/k),y+(int)(v/k)};
    }

    private static void arrow(Graphics2D g,int x,int y,int u,int v,boolean head,float stroke) {
        g.drawLine(x,y,u,v);
        if (!head) return;
        double angle=Math.atan2(v-y,u-x),len=Math.min(Math.hypot(v-y,u-x)/2,stroke*5);
        for (double a : new double[]{angle-.52,angle+.52})
            g.drawLine(u,v,u-(int)(len*Math.cos(a)),v-(int)(len*Math.sin(a)));
    }

    private static BufferedImage icon(String id) {
        var mc=Minecraft.getInstance();
        var item=BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(id));
        try {
            var sprite=mc.getItemRenderer().getModel(new ItemStack(item),mc.level,null,0).getParticleIcon().contents().name();
            var res=mc.getResourceManager().getResource(sprite.withPath("textures/"+sprite.getPath()+".png"));
            if (res.isEmpty()) return null;
            try (var stream=res.get().open()) {
                var original=ImageIO.read(stream);
                if (original==null) return null;
                int size=Math.min(original.getWidth(),original.getHeight());
                var tile=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
                Graphics2D t=tile.createGraphics();
                t.drawImage(original,0,0,32,32,0,0,size,size,null);
                t.dispose();
                var cube=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
                var g=cube.createGraphics();
                g.drawImage(tile,new AffineTransform(1,.5,-1,.5,32,0),null);
                g.drawImage(tile,new AffineTransform(1,.5,0,1,0,16),null);
                g.drawImage(tile,new AffineTransform(1,-.5,0,1,32,32),null);
                g.setComposite(AlphaComposite.SrcAtop);
                g.setColor(new Color(0,0,0,60));
                g.fillPolygon(new int[]{32,64,64,32},new int[]{32,16,48,64},4);
                g.dispose();
                return cube;
            }
        } catch (RuntimeException | java.io.IOException ignored) { return null; }
    }

    private void release() {
        if (image!=null) Minecraft.getInstance().getTextureManager().release(image);
        image=null;
        texture=null;
    }

    @Override public void close() { release(); icons.clear(); history.clear(); }
}
