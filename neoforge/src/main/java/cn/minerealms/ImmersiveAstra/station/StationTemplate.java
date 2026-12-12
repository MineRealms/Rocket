package cn.minerealms.ImmersiveAstra.station;

final class StationTemplate {
    private static final int[] SERVICE_WIDTH = {3, 4, 5, 5, 5, 5, 5, 4, 3};
    private StationTemplate(){}
    private static char legacySymbol(int x,int y,int z){
        if(y==0)return 'D';
        if(z==0){
            if(x==1&&y==1)return 'S';if(x==2&&(y==1||y==2))return 'H';
            if(x==0&&y==1)return 'I';if(x==4&&y==1)return 'O';
            if(x==0&&y==2)return 'F';if(x==4&&y==2)return 'E';
        }
        if((x==0||x==4)&&z>=2&&z<=4&&y==2)return 'W';
        return x==0||x==4||z==0||z==6||y==4?'C':' ';
    }

    static char symbol(int x, int y, int z, StationLayout layout) {
        char legacy = legacySymbol(x, y, z);
        if (!layout.cylindrical()) return legacy;
        if (layout.stacked() && x == 2 && (y == 1 || y == 2) && (z == 0 || z == layout.serviceLength - 1)) return 'P';
        if (z == 0 && (legacy == 'S' || legacy == 'H' || legacy == 'I' || legacy == 'O' || legacy == 'F' || legacy == 'E')) {
            return legacy;
        }
        if (layout == StationLayout.PHASED && z >= 6 && z <= 12) return serviceGallery(x, y, z);
        char cell = StationCylinder.cell(x, y, z, layout.serviceLength, layout);
        return cell == 'F' ? 'D' : cell;
    }

    private static char serviceGallery(int x, int y, int z) {
        int u = Math.abs(x - 2);
        if (y < -2 || y > 6 || u > SERVICE_WIDTH[y + 2]) return ' ';
        if (z == 6 || z == 12) {
            // The collars close the wider volume around the original central passage.
            if (StationCylinder.cell(x, y, 3, 19, StationLayout.EXTENDED) == 'A') return 'A';
            return y == 0 ? 'D' : 'R';
        }
        if (y == 0) return 'D';
        if (u <= 3 && y >= 1 && y <= 4) return 'A';
        if (y == 2 && u >= 4 && z != 9) return 'W';
        return z == 9 ? 'R' : 'C';
    }

    static int coreMin(StationLayout layout) {
        return layout == StationLayout.PHASED ? -3 : layout.cylindrical() ? StationCylinder.MIN : 0;
    }

    static int coreMax(StationLayout layout) {
        return layout == StationLayout.PHASED ? 7 : layout.cylindrical() ? StationCylinder.MAX : 4;
    }

}
