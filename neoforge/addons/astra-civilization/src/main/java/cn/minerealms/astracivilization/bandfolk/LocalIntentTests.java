package cn.minerealms.astracivilization.bandfolk;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Protocol-only tests. Never open a socket, regardless of server configuration. */
@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class LocalIntentTests {
    private static byte[] reply(Map<String,?> choice) {
        return new Gson().toJson(Map.of("choices",List.of(choice))).getBytes(StandardCharsets.UTF_8);
    }

    @GameTest(template="hand_meadow",batch="crew_intent")
    public static void strictIntentProtocol(GameTestHelper t) {
        for (String action : List.of("补货","联产","协作","月球")) {
            for (int count : new int[]{1,16,64}) {
                String text = "{\"count\":"+count+",\"action\":\""+action+"\"}";
                var bytes = reply(Map.of("finish_reason","stop","message",Map.of("role","assistant","content",text)));
                t.assertTrue((action+" "+count).equals(LocalIntent.decode(bytes)),"Wrong normalized command: "+action);
            }
        }
        for (String tier : List.of("LV","MV","HV")) {
            for (int count : new int[]{1,120,1_000_000}) {
                String text = "{\"action\":\"设计\",\"tier\":\""+tier+"\",\"count\":"+count+"}";
                t.assertTrue(("设计 手持 "+count+" "+tier).equals(LocalIntent.parse(text)),"Invalid design normalization");
            }
        }
        for (String action : List.of("进度","复盘"))
            t.assertTrue(action.equals(LocalIntent.parse("{\"action\":\""+action+"\"}")),"Read-only intent");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="crew_intent")
    public static void rejectMalformedResponses(GameTestHelper t) {
        for (String s : List.of("", "{}", "null", "[]", "{action:'进度'}", "进度", "/ia crew 开工",
                "{\"action\":\"确认派工\"}", "{\"action\":\"复盘\",\"count\":1}",
                "{\"action\":\"设计\",\"count\":1}", "{\"action\":\"设计\",\"count\":1000001,\"tier\":\"HV\"}",
                "{\"action\":\"设计\",\"count\":1,\"tier\":\"EV\"}",
                "{\"action\":\"设计\",\"count\":1,\"tier\":\"LV\",\"item\":\"钻石\"}",
                "{\"action\":\"进度\",\"action\":\"协作\",\"count\":8}",
                "{\"action\":\"协作\",\"count\":16,\"count\":12}",
                "{\"action\":\"进度\",\"command\":\"开工\"}", "{\"action\":\"复盘\\n开工\"}",
                "{\"action\":\"进度\"} {\"action\":\"开工\"}", "{\"action\":\"进度\"} trailing",
                "~~~json\n{\"action\":\"复盘\"}\n~~~", "{\"action\":\"补货\",\"count\":3,\"tier\":\"LV\"}"))
            t.assertTrue(LocalIntent.parse(s)==null,"Unsafe content accepted: "+s);
        for (String s : List.of("0","-1","65","1.0","1e1","true","null","\"16\"","7000000000000000","[]","NaN"))
            t.assertTrue(LocalIntent.parse("{\"action\":\"补货\",\"count\":"+s+"}")==null,"Bad count: "+s);
        String valid = "{\"action\":\"进度\"}";
        var message = Map.of("role","assistant","content",valid);
        for (byte[] bad : List.of(new byte[16385],new byte[]{(byte)0xff},valid.getBytes(StandardCharsets.UTF_8),
                reply(Map.of("message",message,"finish_reason","length")),
                reply(Map.of("finish_reason","stop","message",Map.of("role","user","content",valid))),
                reply(Map.of("finish_reason","stop","message",Map.of("role","assistant","content",valid,"tool_calls",List.of()))),
                reply(Map.of("finish_reason","stop","message",Map.of("role","assistant","content","/ia crew 开工")))))
            t.assertTrue(LocalIntent.decode(bad)==null,"Malformed response accepted");
        t.succeed();
    }
}
