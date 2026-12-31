package cn.minerealms.astracivilization.bandfolk;

import java.util.Arrays;

/** Small weighted matching: a responder with two kits can only make one trip this round.
 * Uncovered stops have zero value. A row represents one person, a column one live stop.
 * Bounded by 32 people × 5 stops. Never search terrain or persist a speculative assignment. */
final class DutyCover {
    static double[] losses(double[][] gain) {
        int n=gain.length;
        if (n==0) return new double[0];
        int tasks=gain[0].length;
        if (tasks>5 || n>32) throw new IllegalArgumentException("Dispatch window exceeded");
        double[] losses=new double[n], scores=new double[1<<tasks];
        long[] used=new long[scores.length];
        double best=solve(gain,-1,scores,used);
        long chosen=used[used.length-1];
        for (int i=0;i<n;i++) if ((chosen & 1L<<i)!=0)
            losses[i]=Math.max(0,best-solve(gain,i,scores,used));
        return losses;
    }

    private static double solve(double[][] gain,int skip,double[] scores,long[] used) {
        Arrays.fill(scores,0);
        Arrays.fill(used,0);
        for (int person=0;person<gain.length;person++) {
            if (person==skip) continue;
            // Descending iteration ensures partial assignments still exclude this person.
            for (int mask=scores.length-1;mask>0;mask--) {
                for (int bits=mask;bits!=0;bits&=bits-1) {
                    int bit=Integer.lowestOneBit(bits);
                    double candidate=scores[mask^bit]+gain[person][Integer.numberOfTrailingZeros(bit)];
                    if (candidate>scores[mask]) {
                        scores[mask]=candidate;
                        used[mask]=used[mask^bit] | 1L<<person;
                    }
                }
            }
        }
        return scores[scores.length-1];
    }
}
