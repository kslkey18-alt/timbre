package dev.timbre.sound;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.audiofx.AudioEffect;

public final class SessionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        boolean open = AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(intent.getAction());
        if(!open && !AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION.equals(intent.getAction())) return;
        try {
            int id=intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1);
            String pkg=intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME);
            if(id<=0 || pkg==null || pkg.length()>200 || !pkg.matches("[A-Za-z0-9_]+([.][A-Za-z0-9_]+)*") || pkg.equals(c.getPackageName())) return;
            SoundService.forward(id,pkg,open);
        } catch(RuntimeException ignored) {}
    }
}
