package br.com.mee.companion3008;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONObject;

/**
 * Cola entre o Android, as mensagens e a ligação. Com um carro escolhido, só escuta enquanto o
 * Bluetooth dele estiver conectado. Sem servidor na nuvem, sem arquivo e sem log de conversa.
 */
public class NotificacoesService extends NotificationListenerService implements Ligacao.Ouvinte {
    private static final int AVISO = 1;
    private static final String CANAL = "carro";
    private static NotificacoesService ativo;

    private Mensagens mensagens;
    private volatile Ligacao ligacao;
    private volatile long desde;

    /** a central conectada (porta e senha para mandar arquivo), ou nulo */
    static volatile JSONObject central;

    /** chamado pela tela quando as permissões mudam */
    static void atualizar() {
        NotificacoesService s = ativo;
        if (s != null) { s.parar(); s.ajustar(); }
    }

    private SharedPreferences prefs() { return getSharedPreferences("companion", MODE_PRIVATE); }

    @Override public void onListenerConnected() {
        desfazer();
        ativo = this;
        mensagens = new Mensagens(this);
        ajustar();
    }

    @Override public void onListenerDisconnected() {
        desfazer();
        requestRebind(new ComponentName(this, NotificacoesService.class));
    }

    @Override public void onDestroy() { desfazer(); super.onDestroy(); }

    private void desfazer() {
        if (ativo != this) return;
        ativo = null;
        parar();
    }

    private synchronized void ajustar() {
        if (ativo == this && ligacao == null) {
            ligacao = new Ligacao(prefs(), this);
            ligacao.iniciar();
        }
    }

    private synchronized void parar() {
        if (ligacao != null) { ligacao.parar(); ligacao = null; }
        if (mensagens != null) mensagens.esquecer();
        central = null;
        stopForeground(true);
    }

    // ---------- ligação ----------
    @Override public void conectou(JSONObject ola) {
        desde = System.currentTimeMillis();                 // o que chegou antes não é enviado
        central = ola;
        aviso("Conectado ao carro", true);
    }

    @Override public void caiu() { central = null; stopForeground(true); }

    @Override public void pediu(String nome) { aviso(nome + " quer se conectar. Toque para permitir.", false); }

    @Override public void recebeu(JSONObject o) {
        Ligacao l = ligacao;
        if (l == null || !"resposta".equals(o.optString("tipo"))) return;
        boolean ok = mensagens.responder(o.optString("id"), o.optString("texto"));
        try {
            l.mandar(new JSONObject().put("tipo", "enviada").put("id", o.optString("id")).put("ok", ok));
        } catch (Exception ignorado) { }
    }

    // ---------- notificações ----------
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        Ligacao l = ligacao;
        if (l == null || !l.conectada()) return;
        for (JSONObject o : mensagens.novas(sbn, desde)) l.mandar(o);
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        Ligacao l = ligacao;
        if (l == null || !mensagens.conhece(sbn.getKey())) return;
        try {
            l.mandar(new JSONObject().put("tipo", "removida").put("id", sbn.getKey()));
        } catch (Exception ignorado) { }
    }

    /** aviso fixo com o carro ligado; aviso comum quando ele pede permissão */
    private void aviso(String texto, boolean fixo) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                String canal = fixo ? CANAL : CANAL + "-pedido";
                nm.createNotificationChannel(new NotificationChannel(canal, fixo ? "Carro conectado" : "Pedido de conexão",
                        fixo ? NotificationManager.IMPORTANCE_LOW : NotificationManager.IMPORTANCE_HIGH));
                b = new Notification.Builder(this, canal);
            } else {
                b = new Notification.Builder(this);
            }
            Notification n = b.setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setContentTitle("mee 3008")
                    .setContentText(texto).setOngoing(fixo).setAutoCancel(!fixo)
                    .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build();
            if (!fixo) nm.notify(AVISO + 1, n);
            else if (Build.VERSION.SDK_INT >= 29) startForeground(AVISO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            else startForeground(AVISO, n);
        } catch (RuntimeException recusado) { /* Android 12+ pode negar em segundo plano: segue sem o aviso */ }
    }
}
