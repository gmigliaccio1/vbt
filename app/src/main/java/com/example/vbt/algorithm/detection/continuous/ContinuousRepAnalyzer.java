package com.example.vbt.algorithm.detection.continuous;


import com.example.vbt.algorithm.config.LiftParameters;
import com.example.vbt.algorithm.model.Rep;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class ContinuousRepAnalyzer {
    static final double MAX_DT = 0.06;
    static final double KNOT_WINDOW_S = 0.6;
    static final double KNOT_ACC_MEAN = 0.5;
    static final double KNOT_GYRO_MEAN = 25.0;
    static final double SMOOTH_S = 0.15;
    static final double PEAK_WINDOW_S = 6.0;
    static final int MIN_SPIKE_SAMPLES = 8;
    static final double SHADOW_GAP_S = 1.8;
    static final double SHADOW_RATIO = 0.65;

    private ContinuousRepAnalyzer(){

    }

    public static List<Rep> analyze(double [] t, double[] net, double[] gyroMag, int n,
                                    LiftParameters p, double afterPeakT){
        List<Rep> reps = new ArrayList<>();
        if(n < 20){
            return reps;
        }
        double[] raw = new double[n];
        for(int i = 1; i < n; i++){
            double dt = Math.min(Math.max(t[i] - t[i - 1], 0.0), MAX_DT);
            raw[i] = raw[i - 1] + net[i] * dt;
        }
        double[] v0 = new double[n];
        List<double[]> knots = new ArrayList<>();
        double[] base = driftBaseLine(t, net, gyroMag, raw, n, knots, p);
        for(int i = 0; i < n; i++){
            v0[i] = raw[i] - base[i];
        }
        double fs = (n - 1) / (t[n - 1] - t[0]);
        double[] s = smooth(v0, Math.max(3, (int) Math.round(SMOOTH_S * fs)));
        int[] peaks = findPeaks(s, p.minPeakHeight, (int) Math.round(p.minRepDistanceS * fs),
                (int) Math.round(PEAK_WINDOW_S * fs));
        for(int k = 0; k < peaks.length; k++){
            int pk = peaks[k];
            if(t[pk] <= afterPeakT + 0.5){
                continue;
            }
            if(p.trimRackSpike && k > 0 && t[pk] - t[peaks[k - 1]] <= SHADOW_GAP_S &&
                    s[pk] < SHADOW_RATIO * s[peaks[k - 1]]){
                continue;
            }
            double level = 0.0;
            if(k > 0 && t[pk] - t[peaks[k - 1]] <= p.cycleOffsetMaxS &&
                !hasStillBetween(knots, t[peaks[k - 1]], t[pk])){
                double sum = 0;
                for(int i = peaks[k - 1]; i < pk; i++){
                    sum += v0[i];
                }
                level = sum / (pk - peaks[k - 1]);
            }
            Rep rep = summarize(t, v0, level, gyroMag, n, pk, p);
            if(rep != null && t[n - 1] - rep.endS >= p.repSettleS){
                reps.add(rep);
            }
        }
        List<Rep> numbered = new ArrayList<>();
        for(Rep r : reps){
            numbered.add(r.withNumber(numbered.size() + 1));
        }
        return numbered;
    }

    /**
     * Measures the rep whose peak lies between two times, with the same baseline and rep window as
     * the live detector but without its rejection rules. Used to add a rep by hand.
     */
    public static Rep measureForced(double[] t, double[] net, double[] gyroMag, int n,
                                    LiftParameters p, double fromS, double toS){
        if(n < 20){
            return null;
        }
        double[] raw = new double[n];
        for(int i = 1; i < n; i++){
            double dt = Math.min(Math.max(t[i] - t[i - 1], 0.0), MAX_DT);
            raw[i] = raw[i - 1] + net[i] * dt;
        }
        double[] v0 = new double[n];
        List<double[]> knots = new ArrayList<>();
        double[] base = driftBaseLine(t, net, gyroMag, raw, n, knots, p);
        for(int i = 0; i < n; i++){
            v0[i] = raw[i] - base[i];
        }
        double fs = (n - 1) / (t[n - 1] - t[0]);
        double[] s = smooth(v0, Math.max(3, (int) Math.round(SMOOTH_S * fs)));
        int[] peaks = findPeaks(s, p.minPeakHeight, (int) Math.round(p.minRepDistanceS * fs),
                (int) Math.round(PEAK_WINDOW_S * fs));
        int pk = -1;
        int pkIndex = -1;
        for(int k = 0; k < peaks.length; k++){
            if(t[peaks[k]] >= fromS && t[peaks[k]] <= toS && (pk < 0 || s[peaks[k]] > s[pk])){
                pk = peaks[k];
                pkIndex = k;
            }
        }
        if(pk < 0){
            for(int i = 0; i < n; i++){
                if(t[i] >= fromS && t[i] <= toS && (pk < 0 || s[i] > s[pk])){
                    pk = i;
                }
            }
        }
        if(pk <= 0 || pk >= n - 1){
            return null;
        }
        double level = 0.0;
        if(pkIndex > 0 && t[pk] - t[peaks[pkIndex - 1]] <= p.cycleOffsetMaxS &&
                !hasStillBetween(knots, t[peaks[pkIndex - 1]], t[pk])){
            double sum = 0;
            for(int i = peaks[pkIndex - 1]; i < pk; i++){
                sum += v0[i];
            }
            level = sum / (pk - peaks[pkIndex - 1]);
        }
        return summarize(t, v0, level, gyroMag, n, pk, p, false);
    }

    private static Rep summarize(double[] t, double[] v0, double level, double[] gyro, int n,
                                 int pk, LiftParameters p){
        return summarize(t, v0, level, gyro, n, pk, p, true);
    }

    private static Rep summarize(double[] t, double[] v0, double level, double[] gyro, int n,
                                 int pk, LiftParameters p, boolean applyGates){
        double peakV = v0[pk] - level;
        if(peakV <= 0){
            return null;
        }
        double th = p.repEndFraction * peakV;
        int l = pk;
        while(l > 0 && v0[l] - level > th){
            l--;
        }
        int r = pk;
        while(r < n - 1 && v0[r] - level > th){
            r++;
        }
        if(r >= n - 1 || l == 0 || r <= l + 1){
            return null;
        }
        boolean spikeAllowed = false;
        if(p.trimRackSpike){
            for(int i = pk + 1; i <= r; i++){
                if(gyro[i] > p.maxRepGyroDps){
                    r = i - 1;
                    break;
                }
            }
            if(r <= l + 1){
                return null;
            }
            int spikes = 0;
            for(int i = l + 1; i <= r; i++){
                if(gyro[i] > p.maxRepGyroDps){
                    spikes++;
                }
            }
            spikeAllowed = spikes < MIN_SPIKE_SAMPLES;
        }

        double rom = 0.0;
        double peak = Double.NEGATIVE_INFINITY;
        double gyroSum = 0.0;
        double gyroMax = 0.0;
        for(int i = l + 1; i <= r; i++){
            double v = v0[i] - level;
            rom += 0.5 * (v + (v0[i - 1] - level)) * (t[i] - t[i - 1]);
            peak = Math.max(peak, v);
            gyroSum += gyro[i];
            gyroMax = Math.max(gyroMax, gyro[i]);
        }
        double dur = t[r] - t[l];
        if(applyGates && (dur < p.minRepDurationS || peak < p.minPeakHeight || rom < p.minRomM ||
                rom > p.maxRomM || (gyroMax > p.maxRepGyroDps && !spikeAllowed))){
            return null;
        }
        if(dur <= 0 || rom <= 0){
            return null;
        }
        return new Rep(0, t[l], t[r], rom / dur, peak * p.peakGain,
                gyroSum / (r - l), rom);
    }

    private static boolean hasStillBetween(List<double[]> knots, double from, double to){
        for(double[] k : knots){
            if(k[0] > from + KNOT_WINDOW_S && k[0] < to - KNOT_WINDOW_S){
                return true;
            }
        }
        return false;
    }

    static double[] driftBaseLine(double[] t, double[] net, double[] gyro, double[] raw, int n,
                                  List<double[]> knots, LiftParameters p){
        double fsKnots = (n - 1) / (t[n - 1] - t[0]);
        double [] calm = net;
        if(p.knotSmoothS > 0){
            calm = smooth(net, Math.max(3, (int) Math.round(p.knotSmoothS * fsKnots)));
        }
        scanKnots(t, calm, gyro, raw, n, p.knotAccStd, p.knotWindowS, knots);
        if(p.relaxKnotAccStd > 0 && !knots.isEmpty()){
            double[] calm2 = smooth(net, Math.max(3, (int) Math.round(p.relaxKnotSmoothS * fsKnots)));
            List<double[]> cand = new ArrayList<>();
            scanKnots(t, calm2, gyro, raw, n, p.relaxKnotAccStd, p.knotWindowS, cand);
            List<double[]> strict = new ArrayList<>(knots);
            for(double[] c : cand){
                double b = interpolate(strict, c[0]);
                if(Math.abs(c[1] - b) <= p.relaxKnotTolM){
                    knots.add(c);
                }
            }
            Collections.sort(knots, new Comparator<double[]>(){
                @Override
                public int compare(double[] a, double[] b){
                    return Double.compare(a[0], b[0]);
                }
            });
        }
        double[] base = new double[n];
        int kn = knots.size();
        if(kn == 0){
            return base;
        }
        double[] last = knots.get(kn - 1);
        int k = 0;
        for(int index = 0; index < n; index++){
            double ti = t[index];
            if(ti <= knots.get(0)[0]){
                base[index] = knots.get(0)[1];
            }else if(ti >= last[0]){
                base[index] = last[1];
            }else{
                while(knots.get(k + 1)[0] < ti){
                    k++;
                }
                double[] a = knots.get(k);
                double[] b = knots.get(k + 1);
                base[index] = a[1] + (b[1] - a[1]) * (ti - a[0]) / (b[0] - a[0]);
            }
        }
        return base;
    }


    private static void scanKnots(double[] t, double[] calm, double[] gyro, double[] raw, int n,
                                  double accStd, double windowS, List<double[]> out){
        int i = 0;
        while(i < n){
            int j = i;
            while(j < n && t[j] < t[i] + windowS){
                j++;
            }
            if(j >= n){
                break;
            }
            if(isStill(calm, gyro, i, j, accStd)){
                double m = 0;
                for(int k = i; k < j; k++){
                    m += raw[k];
                }
                out.add(new double[]{t[(i + j) / 2], m / (j - i)});
                i = j;
            }else{
                i += Math.max(1, (j - i) / 4);
            }
        }
    }

    private static double interpolate(List<double[]> kn, double ti){
        double[] first = kn.get(0);
        double[] last = kn.get(kn.size() - 1);
        if(ti <= first[0]){
            return first[1];
        }
        if(ti >= last[0]){
            return last[1];
        }
        int k = 0;
        while(kn.get(k + 1)[0] < ti){
            k++;
        }
        double[] a = kn.get(k);
        double[] b = kn.get(k + 1);
        return a[1] + (b[1] - a[1]) * (ti - a[0]) / (b[0] - a[0]);
    }

    private static boolean isStill(double[] net, double[] gyro, int from, int to, double accStd){
        double m = 0;
        double g = 0;
        for(int i = from; i < to; i++){
            m += net[i];
            g += gyro[i];
        }
        int cnt = to - from;
        m /= cnt;
        g /= cnt;
        double var = 0;
        for(int i = from; i < to; i++){
            var += (net[i] - m) * (net[i] - m);
        }
        return Math.sqrt(var / cnt) < accStd && Math.abs(m) < KNOT_ACC_MEAN
                && g < KNOT_GYRO_MEAN;
    }

    static double[] smooth(double[] x, int w){
        int n = x.length;
        double[] out = new double[n];
        double[] cs = new double[n + 1];
        for(int i = 0; i < n; i++){
            cs[i + 1] = cs[i] + x[i];
        }
        int h = w / 2;
        for(int i = 0; i < n; i++){
            int a = Math.max(0, i - h);
            int b = Math.min(n, i + h + 1);
            out[i] = (cs[b] - cs[a]) / (b - a);
        }
        return out;
    }

    static int[] findPeaks(final double[] s, double minProm, int minDistance, int wLen){
        int n = s.length;
        List<Integer> index = new ArrayList<>();
        for(int i = 1; i < n - 1; i++){
            if(s[i] > s[i - 1] && s[i] >= s[i + 1]){
                double leftMin = s[i];
                for(int j = i - 1; j >= Math.max(0, i - wLen) && s[j] <= s[i]; j--){
                    leftMin = Math.min(leftMin, s[j]);
                }
                double rightMin = s[i];
                for(int j = i + 1; j < Math.min(n, i + wLen) && s[j] <= s[i]; j++){
                    rightMin = Math.min(rightMin, s[j]);
                }
                if(s[i] - Math.max(leftMin, rightMin) >= minProm){
                    index.add(i);
                }
            }
        }
        List<Integer> order = new ArrayList<>();
        Collections.sort(order, new Comparator<Integer>(){
            @Override
            public int compare(Integer a, Integer b){
                return Double.compare(s[b], s[a]);
            }
        });
        boolean[] drop = new boolean[n];
        for(int a : order){
            if(drop[a]){
                continue;
            }
            for(int b : index){
                if(b != a && Math.abs(b - a) < minDistance){
                    drop[b] = true;
                }
            }
        }
        int cnt = 0;
        for(int a : index){
            if(!drop[a]){
                cnt++;
            }
        }
        int[] out = new int[cnt];
        int o = 0;
        for(int a : index){
            if(!drop[a]){
                out[o++] = a;
            }
        }
        return out;
    }
}
