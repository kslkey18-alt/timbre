package dev.timbre.sound;
import java.io.*;
import java.util.*;
/** Writes the plan of every preset as text for the AOSP engine bench. args: outDir strength device(plain|buds|speaker) room quiet */
public class PlanDump {
    static String text(Voicing.Plan p) {
        StringBuilder s = new StringBuilder("arch " + Voicing.FRAME_MS + " " + Voicing.BANDS + " " + Voicing.COMP_BANDS + " 0 1\n");
        for (int c = 0; c < 2; c++) {
            s.append("in " + c + " " + p.input + "\n");
            for (int b = 0; b < Voicing.BANDS; b++) s.append("pre " + c + " " + b + " 1 " + Voicing.EDGES[b] + " " + p.eq[c][b] + "\n");
            for (int b = 0; b < Voicing.COMP_BANDS; b++) s.append("mbc " + c + " " + b + " 1 " + Voicing.COMP_EDGES[b] + " " + p.attack + " " + p.release
                + " " + p.ratio[b] + " " + p.threshold[b] + " " + p.knee + " -120 1 0 " + p.makeup[b] + "\n");
            s.append("lim " + c + " 1 0 " + Voicing.LIMIT_ATTACK + " " + Voicing.LIMIT_RELEASE + " " + Voicing.LIMIT_RATIO + " " + Voicing.LIMIT_AT + " 0\n");
        }
        return s.toString();
    }
    public static void main(String[] a) throws Exception {
        Voicing.Output o = new Voicing.Output("buds".equals(a[2]) ? Fit.BUDS4_PRO : "speaker".equals(a[2]) ? Fit.S26_ULTRA : Fit.NONE, "speaker".equals(a[2]), Float.parseFloat(a[3]), Float.parseFloat(a[4]));
        for (int i = 0; i < Presets.ALL.length; i++) {
            Presets.Sound s = Presets.ALL[i];
            Voicing.Plan p = Voicing.plan(s.gains(o.speaker), Integer.parseInt(a[1]), s.stage, s.detail, o);
            if (p.flat) continue;
            try (Writer w = new OutputStreamWriter(new FileOutputStream(a[0] + "/" + i + ".cfg"), "UTF-8")) { w.write(text(p)); }
            System.out.println(i + " " + s.name + " " + p.input + " " + p.loudness);
        }
    }
}
