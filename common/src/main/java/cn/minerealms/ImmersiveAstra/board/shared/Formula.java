package cn.minerealms.ImmersiveAstra.board.shared;

import java.awt.*;
import java.util.ArrayList;
import java.util.Map;

/** Local math typesetting. Parses only layout primitives and symbol names. */
public final class Formula {
    private static final Map<String,String> SYMBOLS = Map.ofEntries(
            Map.entry("alpha","α"),Map.entry("beta","β"),Map.entry("gamma","γ"),Map.entry("delta","δ"),
            Map.entry("theta","θ"),Map.entry("lambda","λ"),Map.entry("mu","μ"),Map.entry("nu","ν"),
            Map.entry("sigma","σ"),Map.entry("pi","π"),Map.entry("rho","ρ"),Map.entry("phi","φ"),
            Map.entry("omega","ω"),Map.entry("epsilon","ε"),Map.entry("tau","τ"),Map.entry("eta","η"),
            Map.entry("Delta","Δ"),Map.entry("Omega","Ω"),Map.entry("Sigma","Σ"),Map.entry("Phi","Φ"),
            Map.entry("cdot","·"),Map.entry("times","×"),Map.entry("div","÷"),Map.entry("pm","±"),
            Map.entry("approx","≈"),Map.entry("neq","≠"),Map.entry("leq","≤"),Map.entry("geq","≥"),
            Map.entry("sum","∑"),Map.entry("prod","∏"),Map.entry("int","∫"),Map.entry("infty","∞"),
            Map.entry("partial","∂"),Map.entry("nabla","∇"),Map.entry("to","→"),Map.entry("rightarrow","→"),
            Map.entry("Rightarrow","⇒"),Map.entry("circ","°"),Map.entry("quad","  "),Map.entry("left",""),Map.entry("right",""));
    private interface Paint { void draw(int x,int y); }
    private record Box(int width,int above,int below,Paint paint) {}
    private final Graphics2D g;
    private final String text;
    private int at;

    private Formula(Graphics2D g,String value) { this.g=g; text=value; }

    public static void draw(Graphics2D context,String text,int x,int y,int w,int h,boolean math) {
        if (text.isEmpty() || w<1 || h<1) return;
        Graphics2D g=(Graphics2D)context.create();
        try {
            var parser=new Formula(g,text);
            Box box;
            try {
                box=math ? parser.row(48,0) : parser.literal(text,48);
                if (math && parser.at!=text.length()) throw new IllegalArgumentException();
            } catch (IllegalArgumentException invalid) { box=parser.literal(text,48); }
            double scale=Math.min(w/(double)Math.max(1,box.width),h/(double)Math.max(1,box.above+box.below));
            g.clipRect(x,y,w,h);
            g.translate(x,y+(h-(box.above+box.below)*scale)/2);
            g.scale(scale,scale);
            g.setStroke(new BasicStroke(2));
            box.paint.draw(0,box.above);
        } finally { g.dispose(); }
    }

    private Box literal(String s,int size) {
        var font=new Font(Font.DIALOG,Font.PLAIN,size);
        var m=g.getFontMetrics(font);
        return new Box(m.stringWidth(s),m.getAscent(),m.getDescent(),(x,y)->{
            g.setFont(font);
            g.drawString(s,x,y);
        });
    }

    private Box row(int size,int depth) {
        var list=new ArrayList<Box>();
        int w=0,a=0,b=0;
        while (at<text.length() && text.charAt(at)!='}') {
            var part=atom(size,depth);
            list.add(part);
            w+=part.width;
            a=Math.max(a,part.above);
            b=Math.max(b,part.below);
        }
        return new Box(w,a,b,(x,y)->{
            for (Box part : list) { part.paint.draw(x,y); x+=part.width; }
        });
    }

    private Box atom(int size,int depth) {
        if (depth>16 || at>=text.length()) throw new IllegalArgumentException();
        char c=text.charAt(at++);
        if (c=='{') {
            var group=row(size,depth+1);
            if (at>=text.length() || text.charAt(at++)!='}') throw new IllegalArgumentException();
            return group;
        }
        if (c=='^' || c=='_') {
            int shift=c=='^' ? -size/2 : size/3;
            var sub=atom(Math.max(12,size*2/3),depth+1);
            return new Box(sub.width,sub.above-shift,sub.below+shift,(x,y)->sub.paint.draw(x,y+shift));
        }
        if (c!='\\') return literal(String.valueOf(c),size);
        int start=at;
        while (at<text.length() && Character.isLetter(text.charAt(at))) at++;
        String name=text.substring(start,at);
        if (name.isEmpty() && at<text.length()) return literal(String.valueOf(text.charAt(at++)),size);
        if (name.equals("mathrm") || name.equals("text") || name.equals("operatorname")) return atom(size,depth+1);
        if (name.equals("frac") || name.equals("dfrac")) {
            Box top=atom(size,depth+1), bottom=atom(size,depth+1);
            int w=Math.max(top.width,bottom.width)+10, d=size/4;
            return new Box(w,top.above+top.below+d+5,bottom.above+bottom.below-d+5,(x,y)->{
                g.drawLine(x,y-d,x+w,y-d);
                top.paint.draw(x+(w-top.width)/2,y-d-5-top.below);
                bottom.paint.draw(x+(w-bottom.width)/2,y-d+5+bottom.above);
            });
        }
        if (name.equals("sqrt")) {
            var inner=atom(size,depth+1);
            int dx=size/2;
            return new Box(dx+inner.width+3,inner.above+4,inner.below,(x,y)->{
                int high=y-inner.above-2;
                g.drawPolyline(new int[]{x,x+dx/4,x+dx/2,x+dx,x+dx+inner.width},
                        new int[]{y-size/4,y-size/4,y+inner.below,high,high},5);
                inner.paint.draw(x+dx+2,y);
            });
        }
        return literal(SYMBOLS.getOrDefault(name,name),size);
    }
}
