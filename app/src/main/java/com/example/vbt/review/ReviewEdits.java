package com.example.vbt.review;

import com.example.vbt.algorithm.model.Rep;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Manual corrections of a recording (deleted and added reps), kept in a small file next to the
 * CSV. A line is "set,index,del,start" or "set,index,add,start,end,mean,peak,rom".
 */
public final class ReviewEdits {
    private static final double SAME_REP_S = 0.01;

    public static final class Item {
        public final int set;
        public final boolean add;
        public final double start;
        public final double end;
        public final double mean;
        public final double peak;
        public final double rom;

        Item(int set, boolean add, double start, double end, double mean, double peak, double rom){
            this.set = set;
            this.add = add;
            this.start = start;
            this.end = end;
            this.mean = mean;
            this.peak = peak;
            this.rom = rom;
        }
    }

    public static final class ReviewedRep {
        public final Rep rep;
        public final boolean deleted;
        public final boolean added;
        public int number;

        ReviewedRep(Rep rep, boolean deleted, boolean added){
            this.rep = rep;
            this.deleted = deleted;
            this.added = added;
        }
    }

    private final File file;
    private final List<Item> items = new ArrayList<>();

    public ReviewEdits(File csv){
        this.file = new File(csv.getPath() + ".edits.csv");
    }

    public static boolean isEditsFile(File f){
        return f.getName().endsWith(".edits.csv");
    }

    public void load() throws IOException{
        items.clear();
        if(!file.exists()){
            return;
        }
        BufferedReader in = new BufferedReader(new FileReader(file));
        try{
            String line;
            while((line = in.readLine()) != null){
                if(line.isEmpty() || line.charAt(0) == '#'){
                    continue;
                }
                String[] p = line.split(",");
                try{
                    if(p.length >= 4 && p[2].equals("del")){
                        items.add(new Item(Integer.parseInt(p[1]), false, Double.parseDouble(p[3]),
                                0, 0, 0, 0));
                    }else if(p.length >= 8 && p[2].equals("add")){
                        items.add(new Item(Integer.parseInt(p[1]), true, Double.parseDouble(p[3]),
                                Double.parseDouble(p[4]), Double.parseDouble(p[5]),
                                Double.parseDouble(p[6]), Double.parseDouble(p[7])));
                    }
                }catch (NumberFormatException ignored){
                    // skip a damaged line
                }
            }
        }finally {
            in.close();
        }
    }

    public void save() throws IOException{
        BufferedWriter out = new BufferedWriter(new FileWriter(file));
        try{
            out.write("# set,index,action,start_s,end_s,mean,peak,rom\n");
            for(Item it : items){
                if(it.add){
                    out.write(String.format(Locale.US, "set,%d,add,%.3f,%.3f,%.4f,%.4f,%.4f\n",
                            it.set, it.start, it.end, it.mean, it.peak, it.rom));
                }else{
                    out.write(String.format(Locale.US, "set,%d,del,%.3f\n", it.set, it.start));
                }
            }
        }finally {
            out.close();
        }
    }

    public boolean isDeleted(int set, double start){
        return findDelete(set, start) != null;
    }

    public void toggleDelete(int set, double start){
        Item existing = findDelete(set, start);
        if(existing != null){
            items.remove(existing);
        }else{
            items.add(new Item(set, false, start, 0, 0, 0, 0));
        }
    }

    public void addRep(int set, Rep rep){
        items.add(new Item(set, true, rep.startS, rep.endS, rep.meanVelocity, rep.peakVelocity,
                rep.romM));
    }

    public void removeAdded(int set, double start){
        for(int i = 0; i < items.size(); i++){
            Item it = items.get(i);
            if(it.set == set && it.add && Math.abs(it.start - start) < SAME_REP_S){
                items.remove(i);
                return;
            }
        }
    }

    /** The reps of a set as the user sees them: reported ones (some deleted) plus added ones. */
    public List<ReviewedRep> merge(int set, List<Rep> reported){
        List<ReviewedRep> out = new ArrayList<>();
        for(Rep r : reported){
            out.add(new ReviewedRep(r, isDeleted(set, r.startS), false));
        }
        for(Item it : items){
            if(it.set == set && it.add){
                out.add(new ReviewedRep(new Rep(0, it.start, it.end, it.mean, it.peak, 0.0, it.rom),
                        false, true));
            }
        }
        Collections.sort(out, new Comparator<ReviewedRep>(){
            @Override
            public int compare(ReviewedRep a, ReviewedRep b){
                return Double.compare(a.rep.startS, b.rep.startS);
            }
        });
        int number = 0;
        for(ReviewedRep r : out){
            if(!r.deleted){
                number++;
                r.number = number;
            }
        }
        return out;
    }

    private Item findDelete(int set, double start){
        for(Item it : items){
            if(it.set == set && !it.add && Math.abs(it.start - start) < SAME_REP_S){
                return it;
            }
        }
        return null;
    }
}
