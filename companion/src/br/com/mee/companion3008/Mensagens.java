package br.com.mee.companion3008;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Parcelable;
import android.provider.Telephony;
import android.service.notification.StatusBarNotification;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lê as notificações de mensagem e responde por elas. Não sabe nada de transporte, então o modo carro
 * no celular pode usar a mesma classe. Tudo fica só na memória.
 */
class Mensagens {
    private static final int GUARDAR = 30, VISTAS = 300, FOTO = 96;

    private final Context contexto;
    private final Map<String, Notification.Action> respostas = limitado(GUARDAR);
    private final Map<String, Boolean> vistas = limitado(VISTAS);      // só a marca, nunca o texto

    Mensagens(Context contexto) { this.contexto = contexto; }

    private static <V> Map<String, V> limitado(final int maximo) {
        return new LinkedHashMap<String, V>() {
            @Override protected boolean removeEldestEntry(Map.Entry<String, V> e) { return size() > maximo; }
        };
    }

    synchronized void esquecer() { respostas.clear(); vistas.clear(); }

    synchronized boolean conhece(String id) { return respostas.containsKey(id); }

    private boolean interessa(String pacote) {
        return pacote.equals("com.whatsapp") || pacote.equals("com.whatsapp.w4b")
                || pacote.equals("org.telegram.messenger") || pacote.equals(Telephony.Sms.getDefaultSmsPackage(contexto));
    }

    /** eventos "msg" ainda não enviados desta notificação, a partir do momento "desde" */
    synchronized List<JSONObject> novas(StatusBarNotification sbn, long desde) {
        List<JSONObject> saida = new ArrayList<>();
        Notification n = sbn.getNotification();
        if (!interessa(sbn.getPackageName())
                || (n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_ONGOING_EVENT)) != 0) return saida;
        Bundle x = n.extras;
        CharSequence titulo = x.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence grupo = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        if (titulo == null) return saida;
        String id = sbn.getKey(), conversa = (grupo != null ? grupo : titulo).toString();
        Notification.Action resposta = acaoDeResposta(n);
        if (resposta != null) respostas.put(id, resposta); else respostas.remove(id);
        String foto = foto(n);

        // conversa no formato de mensagens: uma entrada por mensagem, em vez de "2 novas mensagens"
        Parcelable[] lista = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (lista != null && lista.length > 0) {
            for (Parcelable p : lista) {
                if (!(p instanceof Bundle)) continue;
                Bundle m = (Bundle) p;
                CharSequence texto = m.getCharSequence("text"), quem = m.getCharSequence("sender");
                long hora = m.getLong("time");
                if (texto == null || quem == null || hora < desde) continue;    // sem remetente = fui eu
                juntar(saida, sbn, conversa, quem.toString(), texto.toString(), hora, foto, resposta != null);
            }
        } else {
            CharSequence texto = x.getCharSequence(Notification.EXTRA_TEXT);
            long hora = n.when > 0 ? n.when : sbn.getPostTime();
            if (texto != null && sbn.getPostTime() >= desde) {
                juntar(saida, sbn, conversa, titulo.toString(), texto.toString(), hora, foto, resposta != null);
            }
        }
        return saida;
    }

    private void juntar(List<JSONObject> saida, StatusBarNotification sbn, String conversa, String remetente,
                        String texto, long hora, String foto, boolean responde) {
        String marca = sbn.getKey() + "|" + hora + "|" + (remetente + "\n" + texto).hashCode();
        if (vistas.put(marca, true) != null) return;                       // notificação só atualizada
        try {
            PackageManager pm = contexto.getPackageManager();
            String app = pm.getApplicationLabel(pm.getApplicationInfo(sbn.getPackageName(), 0)).toString();
            JSONObject o = new JSONObject().put("tipo", "msg").put("id", sbn.getKey()).put("app", app)
                    .put("conversa", conversa).put("remetente", remetente).put("texto", texto)
                    .put("hora", hora).put("responde", responde);
            if (foto != null) o.put("foto", foto);
            saida.add(o);
        } catch (Exception ignorado) { }
    }

    /** foto do contato ou do grupo, pequena, em JPEG base64; null quando a notificação não traz */
    private String foto(Notification n) {
        try {
            Icon icone = n.getLargeIcon();
            Drawable d = icone == null ? null : icone.loadDrawable(contexto);
            if (d == null) return null;
            Bitmap b = Bitmap.createBitmap(FOTO, FOTO, Bitmap.Config.ARGB_8888);
            Canvas tela = new Canvas(b);
            tela.drawColor(Color.BLACK);
            d.setBounds(0, 0, FOTO, FOTO);
            d.draw(tela);
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG, 70, jpeg);
            b.recycle();
            return Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP);
        } catch (Exception semFoto) {
            return null;
        }
    }

    private static Notification.Action acaoDeResposta(Notification n) {
        if (n.actions == null) return null;
        for (Notification.Action a : n.actions) {
            if (a.getRemoteInputs() == null) continue;
            for (RemoteInput r : a.getRemoteInputs()) if (r.getAllowFreeFormInput()) return a;
        }
        return null;
    }

    /** true = o app recebeu a resposta. Não quer dizer que ela chegou ao contato. */
    boolean responder(String id, String texto) {
        Notification.Action a;
        synchronized (this) { a = respostas.get(id); }
        if (a == null || texto.trim().length() == 0) return false;
        Intent i = new Intent();
        Bundle b = new Bundle();
        for (RemoteInput r : a.getRemoteInputs()) if (r.getAllowFreeFormInput()) b.putCharSequence(r.getResultKey(), texto);
        RemoteInput.addResultsToIntent(a.getRemoteInputs(), i, b);
        try {
            a.actionIntent.send(contexto, 0, i);
            return true;
        } catch (PendingIntent.CanceledException expirou) {
            return false;
        }
    }
}
