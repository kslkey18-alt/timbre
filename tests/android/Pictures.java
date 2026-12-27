package dev.timbre.sound;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.HardwareRenderer;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.media.Image;
import android.media.ImageReader;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;

/**
 * Not a check: draws the screens with Android's own renderer, shaders included, into
 * the folder named by -Dtimbre.shots. Needs -Drobolectric.pixelCopyRenderMode=hardware.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 37, qualifiers = "w384dp-h832dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Pictures {
    private FrameLayout frame;
    private Deck deck;

    private static void drawing(boolean on) throws Exception {
        Method m = HardwareRenderer.class.getDeclaredMethod("setDrawingEnabled", boolean.class);
        m.setAccessible(true);
        m.invoke(null, on);
    }
    /** Time goes by while the view is hidden, or every frame of it would be drawn. */
    private void pass(long ms) {
        frame.setVisibility(View.INVISIBLE);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        frame.setVisibility(View.VISIBLE);
    }
    private void shoot(String name) throws Exception {
        int w = frame.getWidth(), h = frame.getHeight();
        RenderNode node = new RenderNode("shot");
        node.setPosition(0, 0, w, h);
        RecordingCanvas c = node.beginRecording(w, h);
        c.drawColor(0xff000000);
        frame.draw(c);
        node.endRecording();
        ImageReader reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1);
        drawing(true);
        HardwareRenderer r = new HardwareRenderer();
        r.setSurface(reader.getSurface());
        r.setContentRoot(node);
        r.start();
        r.createRenderRequest().setWaitForPresent(false).syncAndDraw();
        Image i = reader.acquireNextImage();
        Image.Plane p = i.getPlanes()[0];
        Bitmap b = Bitmap.createBitmap(p.getRowStride() / p.getPixelStride(), h, Bitmap.Config.ARGB_8888);
        b.copyPixelsFromBuffer(p.getBuffer());
        try (FileOutputStream o = new FileOutputStream(System.getProperty("timbre.shots", ".") + "/" + name + ".png")) {
            Bitmap.createBitmap(b, 0, 0, w, h).compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        i.close();
        reader.close();
        r.destroy();
        drawing(false);
    }

    private static State state(String preset, boolean speaker) {
        State s = new State();
        Presets.Sound p = Presets.find(preset);
        s.global = s.confirmed = true;
        s.mode = "mix";
        s.engine = "Dynamics Processing";
        s.bands = Voicing.BANDS;
        s.preset = preset;
        s.gains = p.gains(speaker).clone();
        s.stage = p.stage;
        s.detail = p.detail;
        s.fit = speaker ? Fit.S26_ULTRA.id : Fit.BUDS4_PRO.id;
        s.ownContour = !speaker;
        if (!speaker) {
            s.kind = "bluetooth";
            s.product = "Galaxy Buds4 Pro";
        }
        return s;
    }

    @Test public void draw() throws Exception {
        drawing(false);
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        a.setTheme(R.style.AppTheme);
        deck = new Deck(a, new Shelf(a), new Deck.Host() {
            @Override public void send(String action, Object value) {}
            @Override public void sound(String name, float[] gains, int stage, int detail) {}
            @Override public void system(String what) {}
            @Override public String version() { return ""; }
        });
        frame = new FrameLayout(a);
        frame.addView(deck);
        frame.setVisibility(View.INVISIBLE);
        a.setContentView(frame);
        deck.insets(0, Look.px(a, 34), 0, Look.px(a, 16), 0);
        pass(60);
        deck.live(true);
        deck.receive(state("通透", false));
        pass(3200);
        shoot("home-buds");
        deck.receive(state("低音", true));
        pass(3200);
        shoot("home-speaker");
        deck.receive(state("宽阔", false));
        deck.go(1);
        pass(2600);
        shoot("tuning");
        deck.receive(state("通透", false));
        deck.go(2);
        pass(2600);
        shoot("connection");
        deck.go(0);
        deck.receive(state("人声", false));
        pass(1500);
        deck.open("presets");
        pass(2600);
        shoot("presets");
        drawing(true);
    }
}
