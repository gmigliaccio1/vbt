package com.example.vbt.review;

import com.example.vbt.algorithm.model.Lift;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** A raw CSV recording: the samples, the set markers and the reps the app reported. */
public final class RecordedSession {

    public static final class SetInfo {
        public final int index;
        public final String lift;
        public final double kg;
        public final String tag;
        public final String grip;
        public final double startS;

        SetInfo(int index, String lift, double kg, String tag, String grip, double startS){
            this.index = index;
            this.lift = lift;
            this.kg = kg;
            this.tag = tag;
            this.grip = grip;
            this.startS = startS;
        }

        public Lift liftEnum(){
            try{
                return Lift.valueOf(lift);
            }catch (IllegalArgumentException e){
                return Lift.BENCH;
            }
        }

        public boolean closeGrip(){
            if(grip.equals("close")){
                return true;
            }
            return grip.isEmpty() && tag.toLowerCase(Locale.US).contains("close");
        }

        public String label(){
            String text = lift + " " + trimKg(kg) + " kg";
            if(!tag.isEmpty()){
                text += " [" + tag + "]";
            }
            return text;
        }
    }

    public static final class RepMark {
        public final double startS;
        public final double endS;
        public final double mean;
        public final double peak;
        public final double rom;

        RepMark(double startS, double endS, double mean, double peak, double rom){
            this.startS = startS;
            this.endS = endS;
            this.mean = mean;
            this.peak = peak;
            this.rom = rom;
        }
    }

    public final int n;
    public final double[] t;
    public final double[] ax;
    public final double[] ay;
    public final double[] az;
    public final double[] gx;
    public final double[] gy;
    public final double[] gz;
    public final List<SetInfo> sets;
    public final List<RepMark> reps;

    private RecordedSession(int n, double[][] cols, List<SetInfo> sets, List<RepMark> reps){
        this.n = n;
        this.t = Arrays.copyOf(cols[0], n);
        this.ax = Arrays.copyOf(cols[1], n);
        this.ay = Arrays.copyOf(cols[2], n);
        this.az = Arrays.copyOf(cols[3], n);
        this.gx = Arrays.copyOf(cols[4], n);
        this.gy = Arrays.copyOf(cols[5], n);
        this.gz = Arrays.copyOf(cols[6], n);
        this.sets = sets;
        this.reps = reps;
    }

    public static RecordedSession load(File file) throws IOException{
        double[][] cols = new double[7][1 << 16];
        int n = 0;
        List<SetInfo> sets = new ArrayList<>();
        List<RepMark> reps = new ArrayList<>();
        double lastT = 0.0;
        BufferedReader in = new BufferedReader(new FileReader(file), 1 << 16);
        try{
            in.readLine();
            String line;
            while((line = in.readLine()) != null){
                if(line.isEmpty()){
                    continue;
                }
                if(line.charAt(0) == '#'){
                    if(line.startsWith("# set ")){
                        sets.add(parseSet(line, sets.size(), lastT));
                    }else if(line.startsWith("# rep ")){
                        RepMark mark = parseRep(line);
                        if(mark != null){
                            reps.add(mark);
                        }
                    }
                    continue;
                }
                String[] parts = line.split(",", -1);
                if(parts.length != 7){
                    continue;
                }
                double[] vals = new double[7];
                boolean ok = true;
                for(int i = 0; i < 7; i++){
                    try{
                        vals[i] = Double.parseDouble(parts[i].trim());
                    }catch (NumberFormatException e){
                        ok = false;
                        break;
                    }
                }
                if(!ok || (n > 0 && vals[0] <= cols[0][n - 1])){
                    continue;
                }
                if(n == cols[0].length){
                    for(int c = 0; c < 7; c++){
                        cols[c] = Arrays.copyOf(cols[c], n * 2);
                    }
                }
                for(int c = 0; c < 7; c++){
                    cols[c][n] = vals[c];
                }
                n++;
                lastT = vals[0];
            }
        }finally {
            in.close();
        }
        if(sets.isEmpty()){
            sets.add(new SetInfo(0, "BENCH", 0.0, "no set markers", "", 0.0));
        }
        return new RecordedSession(n, cols, sets, reps);
    }

    public double endOfSet(int index){
        if(index + 1 < sets.size()){
            return sets.get(index + 1).startS;
        }
        if(n == 0){
            return 0.0;
        }
        return t[n - 1];
    }

    public double startOfSet(int index){
        if(index == 0){
            return 0.0;
        }
        return sets.get(index).startS;
    }

    /** Reps of a set, assigned by the time they were lifted, not by when they were reported. */
    public List<RepMark> repsOf(int index){
        double from = startOfSet(index);
        double to = endOfSet(index);
        boolean last = index + 1 >= sets.size();
        List<RepMark> out = new ArrayList<>();
        for(RepMark r : reps){
            if(r.startS >= from && (r.startS < to || last)){
                out.add(r);
            }
        }
        return out;
    }

    public int indexAtOrAfter(double time){
        int lo = 0;
        int hi = n;
        while(lo < hi){
            int mid = (lo + hi) >>> 1;
            if(t[mid] < time){
                lo = mid + 1;
            }else{
                hi = mid;
            }
        }
        return lo;
    }

    private static SetInfo parseSet(String line, int index, double time){
        String lift = "BENCH";
        double kg = 0.0;
        String tag = "";
        String grip = "";
        String[] tokens = line.split(" ");
        for(String token : tokens){
            int eq = token.indexOf('=');
            if(eq <= 0){
                continue;
            }
            String key = token.substring(0, eq);
            String value = token.substring(eq + 1);
            if(key.equals("lift")){
                lift = value;
            }else if(key.equals("kg")){
                try{
                    kg = Double.parseDouble(value);
                }catch (NumberFormatException ignored){
                    kg = 0.0;
                }
            }else if(key.equals("tag")){
                tag = value;
            }else if(key.equals("grip")){
                grip = value;
            }
        }
        return new SetInfo(index, lift, kg, tag, grip, time);
    }

    private static RepMark parseRep(String line){
        double start = Double.NaN;
        double end = Double.NaN;
        double mean = Double.NaN;
        double peak = Double.NaN;
        double rom = Double.NaN;
        String[] tokens = line.split(" ");
        for(String token : tokens){
            int eq = token.indexOf('=');
            if(eq <= 0){
                continue;
            }
            String key = token.substring(0, eq);
            double value;
            try{
                value = Double.parseDouble(token.substring(eq + 1));
            }catch (NumberFormatException e){
                continue;
            }
            if(key.equals("start")){
                start = value;
            }else if(key.equals("end")){
                end = value;
            }else if(key.equals("mean")){
                mean = value;
            }else if(key.equals("peak")){
                peak = value;
            }else if(key.equals("rom")){
                rom = value;
            }
        }
        if(Double.isNaN(start) || Double.isNaN(end) || Double.isNaN(mean) || Double.isNaN(peak)
                || Double.isNaN(rom)){
            return null;
        }
        return new RepMark(start, end, mean, peak, rom);
    }

    static String trimKg(double kg){
        if(kg == Math.rint(kg)){
            return String.valueOf((long) kg);
        }
        return String.valueOf(kg);
    }
}
