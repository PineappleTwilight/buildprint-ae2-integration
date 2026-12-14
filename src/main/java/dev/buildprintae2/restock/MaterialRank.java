package dev.buildprintae2.restock;

/** Lower layers first, then nearer positions, then BuildPrint material order. */
public record MaterialRank(int y, double distanceSquared, int materialOrder) implements Comparable<MaterialRank> {
    @Override
    public int compareTo(MaterialRank other) {
        int byLayer = Integer.compare(y, other.y);
        if (byLayer != 0) {
            return byLayer;
        }
        int byDistance = Double.compare(distanceSquared, other.distanceSquared);
        if (byDistance != 0) {
            return byDistance;
        }
        return Integer.compare(materialOrder, other.materialOrder);
    }
}
