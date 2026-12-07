import cn.minerealms.ImmersiveAstra.launch.FoundationLayout;

public final class FoundationLayoutChecks {
    public static void main(String[] args) {
        check(FoundationLayout.WIDTH == 64 && FoundationLayout.DEPTH == 56, "Model footprint changed");
        check(FoundationLayout.HEIGHT <= 20, "GT pattern must not require the service tower");
        long controllers = FoundationLayout.requiredCells().stream().filter(c -> c.symbol() == 'S').count();
        check(controllers == 1, "Exactly one controller required");
        for (char port : new char[]{'E', 'I', 'F', 'O', 'D'}) {
            var cells = FoundationLayout.requiredCells().stream().filter(c -> c.symbol() == port).toList();
            check(cells.size() == (port == 'F' ? 2 : 1), "Missing port: " + port);
            check(cells.stream().allMatch(c -> c.z() == 0 && c.y() == FoundationLayout.CONTROLLER_Y),
                    "Ports must remain accessible from the front service bay");
        }
        check(FoundationLayout.symbolAt(31, 7, 28) == ' ', "Exhaust channel was filled");
        check(FoundationLayout.symbolAt(10, 7, 28) == 'C', "Missing deck support");
        for (int z = 0; z < FoundationLayout.DEPTH; z++) {
            String[] aisle = FoundationLayout.aisle(z);
            check(aisle.length == FoundationLayout.HEIGHT, "Inconsistent pattern height");
            for (String row : aisle) check(row.length() == FoundationLayout.WIDTH, "Inconsistent pattern width");
        }
        System.out.println("PASS: footprint, height, accessible ports, open channel and pattern dimensions; "
                + FoundationLayout.requiredCells().size() + " required blocks");
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
