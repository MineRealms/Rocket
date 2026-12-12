package cn.minerealms.ImmersiveAstra.telemetry;

import com.gregtechceu.gtceu.api.GTValues;
import com.google.gson.Gson;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Shared with the Blender exporter. The origin is the bottom center of the entrance wall. */
public final class TelemetryLayout {
    public static final int WIDTH = 33, DEPTH = 25, HEIGHT = 9;
    public static final int CONTROLLER_X = -5, CONTROLLER_Y = 1;
    private static final String[][] AISLES = read();

    private TelemetryLayout() {}

    private static String[][] read() {
        try (var resource = TelemetryLayout.class.getResourceAsStream("/data/immersiveastra/telemetry/center_layout.json");
             var input = new InputStreamReader(java.util.Objects.requireNonNull(resource), StandardCharsets.UTF_8)) {
            var aisles = new Gson().fromJson(input, String[][].class);
            if (aisles.length != DEPTH) throw new IllegalStateException("Wrong telemetry layout depth");
            for (var aisle : aisles) {
                if (aisle.length != HEIGHT) throw new IllegalStateException("Wrong telemetry layout height");
                for (var row : aisle) if (row.length() != WIDTH) throw new IllegalStateException("Wrong telemetry layout width");
            }
            return aisles;
        } catch (Exception error) {
            throw new IllegalStateException("Cannot read telemetry center layout", error);
        }
    }

    static String[] fullAisle(int depth) { return AISLES[depth].clone(); }

    public static String[] aisle(int depth) {
        var rows = fullAisle(depth);
        for (int y = 1; y <= 3; y++) {
            var row = new StringBuilder(rows[y]);
            for (int x = 0; x < row.length(); x++) {
                if (row.charAt(x) == 'R' && !TelemetrySystems.rackRequired(GTValues.EV, x - WIDTH / 2, depth)) {
                    row.setCharAt(x, ' ');
                }
            }
            rows[y] = row.toString();
        }
        return rows;
    }

    public static BlockPos origin(BlockPos controller, Direction facing) {
        return controller.relative(facing.getClockWise(), -CONTROLLER_X).below(CONTROLLER_Y);
    }

    public static char symbol(BlockPos origin, Direction facing, BlockPos pos) {
        var delta = pos.subtract(origin);
        var right = facing.getClockWise();
        var back = facing.getOpposite();
        int x = delta.getX() * right.getStepX() + delta.getZ() * right.getStepZ() + WIDTH / 2;
        int z = delta.getX() * back.getStepX() + delta.getZ() * back.getStepZ();
        int y = delta.getY();
        return x >= 0 && x < WIDTH && y >= 0 && y < HEIGHT && z >= 0 && z < DEPTH ? AISLES[z][y].charAt(x) : ' ';
    }
}
