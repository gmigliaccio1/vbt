package com.example.vbt;

import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.vbt.algorithm.detection.continuous.ReviewCurve;
import com.example.vbt.algorithm.model.Rep;
import com.example.vbt.review.RecordedSession;
import com.example.vbt.review.ReviewEdits;
import com.example.vbt.review.VelocityGraphView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shows the velocity curve of a recorded set with the detected reps on it, and lets the user
 * delete wrong reps or add missed ones. The corrections are saved next to the CSV file.
 */
public class ReviewActivity extends AppCompatActivity implements VelocityGraphView.Listener {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private TextView tvFile;
    private TextView tvSummary;
    private Spinner spSets;
    private VelocityGraphView graph;
    private LinearLayout llReps;
    private Button btnAddRep;

    private File csvFile;
    private RecordedSession session;
    private ReviewEdits edits;
    private ReviewCurve curve;
    private int setIndex = -1;
    private int loadToken = 0;
    private boolean addMode = false;
    private List<ReviewEdits.ReviewedRep> shown = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_review);
        final int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.reviewRoot),
                (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad);
            return insets;
        });
        tvFile = findViewById(R.id.tvReviewFile);
        tvSummary = findViewById(R.id.tvReviewSummary);
        spSets = findViewById(R.id.spReviewSets);
        graph = findViewById(R.id.velocityGraph);
        llReps = findViewById(R.id.llReviewReps);
        btnAddRep = findViewById(R.id.btnAddRep);
        graph.setListener(this);
        findViewById(R.id.btnZoomIn).setOnClickListener((View v) -> graph.zoom(0.6));
        findViewById(R.id.btnZoomOut).setOnClickListener((View v) -> graph.zoom(1.0 / 0.6));
        findViewById(R.id.btnFit).setOnClickListener((View v) -> graph.fit());
        findViewById(R.id.btnReviewFile).setOnClickListener((View v) -> chooseFile());
        btnAddRep.setOnClickListener((View v) -> setAddMode(!addMode));
        spSets.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id){
                if(position != setIndex){
                    showSet(position);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent){
                // nothing to do
            }
        });
        List<File> files = recordings();
        if(files.isEmpty()){
            tvFile.setText("No recordings yet. Record a set first.");
            return;
        }
        openFile(files.get(0));
    }

    @Override
    protected void onDestroy(){
        super.onDestroy();
        worker.shutdownNow();
    }

    private File rawDir(){
        File dir = getExternalFilesDir("raw");
        if(dir == null || !dir.exists()){
            dir = new File(getFilesDir(), "raw");
        }
        return dir;
    }

    private List<File> recordings(){
        List<File> out = new ArrayList<>();
        File[] all = rawDir().listFiles();
        if(all != null){
            for(File f : all){
                if(f.getName().endsWith(".csv") && !ReviewEdits.isEditsFile(f)){
                    out.add(f);
                }
            }
        }
        Collections.sort(out, new Comparator<File>(){
            @Override
            public int compare(File a, File b){
                return b.getName().compareTo(a.getName());
            }
        });
        return out;
    }

    private void chooseFile(){
        final List<File> files = recordings();
        if(files.isEmpty()){
            return;
        }
        String[] names = new String[files.size()];
        for(int i = 0; i < names.length; i++){
            names[i] = files.get(i).getName().replace("stream_", "").replace(".csv", "");
        }
        new AlertDialog.Builder(this)
                .setTitle("Recording")
                .setItems(names, (d, which) -> openFile(files.get(which)))
                .show();
    }

    private void openFile(final File file){
        csvFile = file;
        session = null;
        curve = null;
        setIndex = -1;
        final int token = ++loadToken;
        tvFile.setText("Loading " + file.getName() + " ...");
        tvSummary.setText("");
        llReps.removeAllViews();
        worker.execute(new Runnable(){
            @Override
            public void run(){
                RecordedSession loaded = null;
                ReviewEdits loadedEdits = new ReviewEdits(file);
                String error = null;
                try{
                    loaded = RecordedSession.load(file);
                    loadedEdits.load();
                }catch (IOException e){
                    error = String.valueOf(e.getMessage());
                }
                final RecordedSession fs = loaded;
                final String fe = error;
                main.post(new Runnable(){
                    @Override
                    public void run(){
                        if(token != loadToken){
                            return;
                        }
                        if(fs == null){
                            tvFile.setText("Cannot read file: " + fe);
                            return;
                        }
                        session = fs;
                        edits = loadedEdits;
                        tvFile.setText(file.getName().replace("stream_", "").replace(".csv", ""));
                        List<String> labels = new ArrayList<>();
                        for(int i = 0; i < fs.sets.size(); i++){
                            labels.add((i + 1) + ": " + fs.sets.get(i).label() + " ("
                                    + fs.repsOf(i).size() + " reps)");
                        }
                        ArrayAdapter<String> adapter = new ArrayAdapter<>(ReviewActivity.this,
                                android.R.layout.simple_spinner_dropdown_item, labels);
                        spSets.setAdapter(adapter);
                        int pick = lastSetWithReps(fs);
                        spSets.setSelection(pick);
                        showSet(pick);
                    }
                });
            }
        });
    }

    private static int lastSetWithReps(RecordedSession s){
        for(int i = s.sets.size() - 1; i >= 0; i--){
            if(!s.repsOf(i).isEmpty()){
                return i;
            }
        }
        return s.sets.size() - 1;
    }

    private void showSet(final int index){
        if(session == null){
            return;
        }
        setIndex = index;
        curve = null;
        setAddMode(false);
        graph.setData(new double[0], new double[0], 0, 10);
        shown = new ArrayList<>();
        graph.setReps(shown);
        tvSummary.setText("Building the curve ...");
        final int token = ++loadToken;
        final RecordedSession s = session;
        worker.execute(new Runnable(){
            @Override
            public void run(){
                RecordedSession.SetInfo info = s.sets.get(index);
                int from = s.indexAtOrAfter(s.startOfSet(index));
                int to = s.indexAtOrAfter(s.endOfSet(index));
                if(index + 1 >= s.sets.size()){
                    to = s.n;
                }
                final ReviewCurve built = ReviewCurve.build(info.liftEnum(), info.closeGrip(),
                        s.t, s.ax, s.ay, s.az, s.gx, s.gy, s.gz, from, to);
                main.post(new Runnable(){
                    @Override
                    public void run(){
                        if(token != loadToken || index != setIndex){
                            return;
                        }
                        curve = built;
                        if(built == null){
                            tvSummary.setText("This set is too short to draw.");
                            return;
                        }
                        double[] range = built.activeRange();
                        graph.setData(built.t, built.smooth, range[0], range[1]);
                        refreshReps();
                    }
                });
            }
        });
    }

    private List<Rep> reportedReps(){
        List<Rep> list = new ArrayList<>();
        for(RecordedSession.RepMark m : session.repsOf(setIndex)){
            list.add(new Rep(0, m.startS, m.endS, m.mean, m.peak, 0.0, m.rom));
        }
        return list;
    }

    private void refreshReps(){
        if(session == null || edits == null || setIndex < 0){
            return;
        }
        shown = edits.merge(setIndex, reportedReps());
        graph.setReps(shown);
        llReps.removeAllViews();
        int count = 0;
        double sumMean = 0.0;
        for(final ReviewEdits.ReviewedRep r : shown){
            TextView row = new TextView(this);
            String status = r.deleted ? "  (deleted)" : r.added ? "  (added)" : "";
            String head = r.deleted ? "x" : "#" + r.number;
            row.setText(String.format(Locale.US,
                    "%s   mean %.3f   peak %.3f m/s   ROM %.0f cm   %.2f s   @%.0fs%s",
                    head, r.rep.meanVelocity, r.rep.peakVelocity, r.rep.romM * 100.0,
                    r.rep.endS - r.rep.startS, r.rep.startS, status));
            row.setTextSize(14f);
            row.setPadding(0, 14, 0, 14);
            row.setAlpha(r.deleted ? 0.45f : 1f);
            row.setOnClickListener((View v) -> {
                graph.showRange(r.rep.startS, r.rep.endS);
                onRepTapped(r);
            });
            llReps.addView(row);
            if(!r.deleted){
                count++;
                sumMean += r.rep.meanVelocity;
            }
        }
        RecordedSession.SetInfo info = session.sets.get(setIndex);
        String grip = info.lift.equals("BENCH") ? (info.closeGrip() ? ", close grip" : ", comp grip") : "";
        tvSummary.setText(String.format(Locale.US, "%s%s: %d reps%s", info.label(), grip, count,
                count > 0 ? String.format(Locale.US, ", average mean %.3f m/s", sumMean / count) : ""));
    }

    private void setAddMode(boolean on){
        addMode = on;
        graph.setAddMode(on);
        btnAddRep.setText(on ? "Drag over the rep ..." : "Add rep");
    }

    @Override
    public void onRepTapped(final ReviewEdits.ReviewedRep r){
        final int set = setIndex;
        String text = String.format(Locale.US, "mean %.3f m/s\npeak %.3f m/s\nROM %.1f cm\n"
                + "duration %.2f s", r.rep.meanVelocity, r.rep.peakVelocity, r.rep.romM * 100.0,
                r.rep.endS - r.rep.startS);
        String action = r.added ? "Remove" : r.deleted ? "Restore" : "Delete";
        new AlertDialog.Builder(this)
                .setTitle(r.deleted ? "Deleted rep" : "Rep " + r.number)
                .setMessage(text)
                .setPositiveButton(action, (d, w) -> {
                    if(r.added){
                        edits.removeAdded(set, r.rep.startS);
                    }else{
                        edits.toggleDelete(set, r.rep.startS);
                    }
                    saveEdits();
                    refreshReps();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    @Override
    public void onRangeSelected(final double startS, final double endS){
        final ReviewCurve c = curve;
        final int set = setIndex;
        setAddMode(false);
        if(c == null){
            return;
        }
        worker.execute(new Runnable(){
            @Override
            public void run(){
                final Rep measured = c.measure(startS, endS);
                main.post(new Runnable(){
                    @Override
                    public void run(){
                        graph.clearSelection();
                        if(measured == null){
                            Toast.makeText(ReviewActivity.this,
                                    "No movement found in that stretch", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        confirmAdd(set, measured);
                    }
                });
            }
        });
    }

    private void confirmAdd(final int set, final Rep rep){
        String text = String.format(Locale.US, "mean %.3f m/s\npeak %.3f m/s\nROM %.1f cm\n"
                + "duration %.2f s\n(from %.1f s to %.1f s)", rep.meanVelocity, rep.peakVelocity,
                rep.romM * 100.0, rep.endS - rep.startS, rep.startS, rep.endS);
        new AlertDialog.Builder(this)
                .setTitle("Add this rep?")
                .setMessage(text)
                .setPositiveButton("Add", (d, w) -> {
                    if(set != setIndex){
                        return;
                    }
                    edits.addRep(set, rep);
                    saveEdits();
                    refreshReps();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveEdits(){
        try{
            edits.save();
        }catch (IOException e){
            Toast.makeText(this, "Could not save the corrections", Toast.LENGTH_LONG).show();
        }
    }
}
