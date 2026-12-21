package br.com.mee.launcher3008;

import android.app.Notification;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;

/**
 * Acesso às notificações: deixa o Android mostrar o que está tocando e permite ler a instrução da rota do
 * Google Maps ou do Waze. Nenhuma outra notificação é olhada.
 */
public class Musica extends NotificationListenerService {
    @Override
    public void onListenerConnected() {
        try {
            for (StatusBarNotification n : getActiveNotifications()) onNotificationPosted(n);
        } catch (Exception e) { /* ainda sem acesso */ }
    }

    private static boolean deRota(StatusBarNotification n) {
        String p = n.getPackageName();
        return (p.equals("com.google.android.apps.maps") || p.equals("com.waze")) && n.isOngoing();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification s) {
        if (!deRota(s)) return;
        try {
            Bundle e = s.getNotification().extras;
            CharSequence titulo = e.getCharSequence(Notification.EXTRA_TITLE), texto = e.getCharSequence(Notification.EXTRA_TEXT),
                    resumo = e.getCharSequence(Notification.EXTRA_SUB_TEXT);
            if (titulo == null) return;
            JSONObject j = new JSONObject().put("titulo", titulo.toString()).put("texto", texto == null ? "" : texto.toString())
                    .put("resumo", resumo == null ? "" : resumo.toString());
            String seta = desenho(s.getNotification().getLargeIcon());
            if (seta != null) j.put("seta", seta);
            Carro.por("maps", j);
        } catch (Exception erro) {
            Carro.por("erroMaps", erro.toString());
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification s) {
        if (deRota(s)) Carro.por("maps", null);
    }

    private String desenho(Icon icone) {
        try {
            Drawable d = icone == null ? null : icone.loadDrawable(this);
            if (d == null) return null;
            Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, 128, 128);
            d.draw(new Canvas(b));
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, png);
            return "data:image/png;base64," + Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }
}
