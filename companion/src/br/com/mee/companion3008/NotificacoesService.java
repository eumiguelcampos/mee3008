package br.com.mee.companion3008;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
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
    private boolean noCarro;

    private final BroadcastReceiver bluetooth = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d == null || !d.getAddress().equals(carro())) return;
            noCarro = BluetoothDevice.ACTION_ACL_CONNECTED.equals(i.getAction());
            ajustar();
        }
    };

    /** chamado pela tela quando o usuário liga, desliga ou troca o carro */
    static void atualizar() {
        NotificacoesService s = ativo;
        if (s != null) { s.parar(); s.procurarCarro(); s.ajustar(); }
    }

    private SharedPreferences prefs() { return getSharedPreferences("companion", MODE_PRIVATE); }
    private String carro() { return prefs().getString("carro", ""); }

    @Override public void onListenerConnected() {
        desfazer();
        ativo = this;
        mensagens = new Mensagens(this);
        IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        registerReceiver(bluetooth, f);
        procurarCarro();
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
        unregisterReceiver(bluetooth);
        parar();
    }

    /** o carro pode já estar conectado quando o serviço começa */
    private void procurarCarro() {
        noCarro = false;
        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        if (bt == null || carro().isEmpty()) return;
        BluetoothProfile.ServiceListener achar = new BluetoothProfile.ServiceListener() {
            @Override public void onServiceConnected(int perfil, BluetoothProfile p) {
                try {
                    for (BluetoothDevice d : p.getConnectedDevices()) {
                        if (d.getAddress().equals(carro())) { noCarro = true; ajustar(); }
                    }
                } catch (SecurityException semPermissao) { /* a tela pede a permissão */ }
                bt.closeProfileProxy(perfil, p);
            }
            @Override public void onServiceDisconnected(int perfil) { }
        };
        bt.getProfileProxy(this, achar, BluetoothProfile.HEADSET);
        bt.getProfileProxy(this, achar, BluetoothProfile.A2DP);
    }

    private synchronized void ajustar() {
        boolean escutar = ativo == this && prefs().getBoolean("ligado", false) && (carro().isEmpty() || noCarro);
        if (!escutar) {
            parar();
        } else if (ligacao == null) {
            ligacao = new Ligacao(prefs().getString("codigo", ""), this);
            ligacao.iniciar();
        }
    }

    private synchronized void parar() {
        if (ligacao != null) { ligacao.parar(); ligacao = null; }
        if (mensagens != null) mensagens.esquecer();
        stopForeground(true);
    }

    // ---------- ligação ----------
    @Override public void conectou() {
        desde = System.currentTimeMillis();                 // o que chegou antes não é enviado
        avisoFixo();
    }

    @Override public void caiu() { stopForeground(true); }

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

    /** aviso fixo enquanto há central: ajuda o Android a não encerrar o serviço */
    private void avisoFixo() {
        try {
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                getSystemService(NotificationManager.class).createNotificationChannel(
                        new NotificationChannel(CANAL, "Carro conectado", NotificationManager.IMPORTANCE_LOW));
                b = new Notification.Builder(this, CANAL);
            } else {
                b = new Notification.Builder(this);
            }
            Notification n = b.setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                    .setContentTitle("Enviando mensagens para o carro").setOngoing(true).build();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(AVISO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            } else {
                startForeground(AVISO, n);
            }
        } catch (RuntimeException recusado) { /* Android 12+ pode negar em segundo plano: segue sem o aviso */ }
    }
}
