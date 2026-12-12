import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Original 16 px sprites. Run java art/FlightSprites.java from multiversion. */
public class FlightSprites {
    static final String[] ENGINE = {
        "     kkkkkk     ",
        "   kkSwwwwSkk   ",
        "  kSskLLLLksSk  ",
        "  kskSWwwWSksk  ",
        "  kskcCLLCcksk  ",
        "  kSkcCLLCckSk  ",
        "  kskcCLLCcksk  ",
        "  kskSssssSksk  ",
        "   kSWSSSSSsk   ",
        "    kskccksk    ",
        "    kskCCksk    ",
        "   kSskLLksSk   ",
        "   kskssssksk   ",
        "  kSWSSSSSSSsk  ",
        "  kkkcccccckkk  ",
        "                "
    };
    static final String[] BUCKET = {
        "                ",
        "                ",
        "   kkkkkkkkkk   ",
        "  kSWWWWWWSSsk  ",
        " kSccCCCCCCCCsk ",
        " kscLLLCCCLCCck ",
        " kSsssssssssssk ",
        " kSWWSSSSSSSssk ",
        "  kWSSSccSSssk  ",
        "  kWSScLLcSssk  ",
        "  kSSScCCcSssk  ",
        "   kSSSccSssk   ",
        "   kWSSSSSssk   ",
        "    kssssssk    ",
        "     kkkkkk     ",
        "                "
    };
    static void draw(String id, String[] rows, int[] palette) throws Exception {
        var sprite = new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
        for (int y=0; y<rows.length; y++) for (int x=0; x<rows[y].length(); x++) {
            int key = "ksSWwcCL".indexOf(rows[y].charAt(x));
            if (key >= 0) sprite.setRGB(x,y,0xff000000 | palette[key]);
        }
        ImageIO.write(sprite,"png",new File("src/main/resources/assets/immersiveastra/textures/item/"+id+".png"));
    }
    public static void main(String[] args) throws Exception {
        for (String type : new String[]{"chemical","thaumic","starlight"}) {
            int[] palette = switch (type) {
                case "thaumic" -> new int[]{0x21192e,0x504361,0x978ca9,0xeee6f4,0xffd285,0x673388,0xc15ce2,0xf7c1ff};
                case "starlight" -> new int[]{0x101d36,0x405472,0x7f9ac2,0xd5ecff,0xffdb85,0x22669b,0x42cceb,0xe3ffff};
                default -> new int[]{0x172232,0x384453,0x7c93a4,0xd9f6ff,0xeec170,0x19644e,0x3dce83,0xaaffbc};
            };
            if (!type.equals("chemical")) {
                draw(type+"_propellant_bucket",BUCKET,palette);
                draw(type+"_engine_ev",ENGINE,palette);
                var advanced = ENGINE.clone();
                advanced[3]="  kwkSWwwWSkwk  ";
                advanced[4]=" kWwkCLWWLCkwWk ";
                advanced[5]=" kwSkCLWWLCkSwk ";
                advanced[6]=" ksskCLWWLCkssk ";
                advanced[11]="  kwSskLLksSwk  ";
                advanced[13]="  kwWwwwwwwWwk  ";
                draw(type+"_engine_iv",advanced,palette);
            }
            draw(type+"_badge",new String[]{"","","","","","","","","","","           kkkk","          kLCCck","          kCCcck","           kkkk"},palette);
            if (!type.equals("chemical")) draw(type+"_badge_iv",new String[]{"","","","","","","","           kkkk","          kLCCck","          kCCcck","           kkkk","          kLCCck","          kCCcck","           kkkk"},palette);
        }
    }
}
