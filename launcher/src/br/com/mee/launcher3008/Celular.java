package br.com.mee.launcher3008;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.DhcpInfo;
import android.net.wifi.WifiManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.io.Closeable;
import java.net.Socket;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lado da central no companion: procura o celular sozinha, por Bluetooth e depois pela rede local.
 * Nada chega antes do usuário tocar em Permitir no celular. As conversas ficam só na memória.
 */
final class Celular {
    private static final int PORTA = 8377, LIMITE = 65536;
    private static Context app;
    private static final UUID SERVICO = UUID.fromString("7b3f1c9a-3008-4d2e-9a51-6c2a5d0e3008");
    private static volatile Closeable ligacao;
    private static volatile OutputStream saidaAtual;
    private static volatile String situacao = "desligado", bluetooth = "";
    private static final LinkedHashMap<String, JSONObject> mensagens = new LinkedHashMap<>();
    private static Thread fio;

    private static SharedPreferences prefs() { return app.getSharedPreferences("mee", 0); }

    static synchronized void iniciar(Context c) {
        app = c.getApplicationContext();
        if (fio != null) return;
        fio = new Thread() {
            public void run() { laco(); }
        };
        fio.start();
    }

    static void configurar(boolean ligado) {
        if (app == null) return;
        prefs().edit().putBoolean("msgLigado", ligado).apply();
        if (!ligado) synchronized (mensagens) { mensagens.clear(); }
        fechar();
        synchronized (Celular.class) { Celular.class.notifyAll(); }
    }

    static String estado() {
        if (app == null) return "{}";
        try {
            JSONArray a = new JSONArray();
            synchronized (mensagens) { for (JSONObject m : mensagens.values()) a.put(m); }
            return new JSONObject().put("ligado", prefs().getBoolean("msgLigado", true))
                    .put("situacao", situacao).put("bluetooth", bluetooth).put("mensagens", a).toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    static void responder(final String id, final String texto) {
        new Thread() {
            public void run() {
                try {
                    mandar(new JSONObject().put("tipo", "resposta").put("id", id).put("texto", texto));
                } catch (Exception e) {
                    marcar(id, "Não enviada");
                }
            }
        }.start();
        marcar(id, "Enviando...");
    }

    private static void marcar(String id, String estado) {
        synchronized (mensagens) {
            JSONObject m = mensagens.get(id);
            if (m != null) try { m.put("estado", estado); } catch (Exception e) { /* sem estado */ }
        }
    }

    private static synchronized void mandar(JSONObject o) throws Exception {
        OutputStream saida = saidaAtual;
        if (saida == null) throw new IOException("sem celular");
        saida.write((o.toString() + "\n").getBytes("UTF-8"));
        saida.flush();
    }

    private static void fechar() {
        Closeable s = ligacao;
        if (s != null) try { s.close(); } catch (IOException e) { /* já fechado */ }
    }

    private static String roteador() {
        WifiManager w = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
        DhcpInfo d = w == null ? null : w.getDhcpInfo();
        if (d == null || d.gateway == 0) return null;
        int g = d.gateway;
        return (g & 255) + "." + (g >> 8 & 255) + "." + (g >> 16 & 255) + "." + (g >> 24 & 255);
    }

    /** identifica esta central para o celular lembrar da permissão */
    private static String chave() {
        String c = prefs().getString("msgChave", "");
        if (c.isEmpty()) {
            byte[] b = new byte[16];
            new java.security.SecureRandom().nextBytes(b);
            StringBuilder t = new StringBuilder();
            for (byte x : b) t.append(String.format("%02x", x & 255));
            c = t.toString();
            prefs().edit().putString("msgChave", c).apply();
        }
        return c;
    }

    private static void laco() {
        while (true) {
            if (!prefs().getBoolean("msgLigado", true)) situacao = "desligado";
            else if (!porBluetooth()) porRede();
            synchronized (Celular.class) {
                try { Celular.class.wait(4000); } catch (InterruptedException e) { return; }
            }
        }
    }

    /** tenta cada aparelho pareado; verdadeiro se conversou com o celular */
    private static boolean porBluetooth() {
        try {
            BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
            if (bt == null) { bluetooth = "o Android da central não tem Bluetooth para apps"; return false; }
            if (!bt.isEnabled()) { bluetooth = "Bluetooth do Android desligado"; return false; }
            int pareados = bt.getBondedDevices().size();
            bluetooth = "Bluetooth do Android ligado, " + pareados + " pareado(s)";
            for (BluetoothDevice d : bt.getBondedDevices()) {
                try (BluetoothSocket s = d.createRfcommSocketToServiceRecord(SERVICO)) {
                    s.connect();
                    if (conversar(s, s.getInputStream(), s.getOutputStream(), "Bluetooth")) return true;
                } catch (IOException naoEsseAparelho) { /* tenta o próximo */ }
            }
        } catch (Exception e) {
            bluetooth = "Bluetooth indisponível";
        }
        return false;
    }

    private static void porRede() {
        String endereco = roteador();
        if (endereco == null) { situacao = "procurando o celular"; return; }
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(endereco, PORTA), 4000);
            s.setSoTimeout(30000);
            conversar(s, s.getInputStream(), s.getOutputStream(), "Wi-Fi");
        } catch (Exception e) {
            situacao = "procurando o celular";
        }
    }

    private static boolean conversar(Closeable conexao, InputStream entrada, OutputStream saida, String via) {
        boolean respondeu = false, apresentou = false;
        try {
            ligacao = conexao;
            saidaAtual = saida;
            Arquivos.ligar(app);
            JSONObject ola = new JSONObject().put("tipo", "ola").put("versao", 2).put("chave", chave())
                    .put("nome", "Peugeot 3008").put("porta", Arquivos.PORTA).put("senha", Arquivos.senha());
            String ip = Arquivos.ip();
            if (ip != null) ola.put("ip", ip);
            mandar(ola);
            while (true) {
                JSONObject o = new JSONObject(linha(entrada));
                String tipo = o.optString("tipo"), id = o.optString("id");
                respondeu = true;
                if (tipo.equals("aguarde")) situacao = "toque em Permitir no celular";
                else if (tipo.equals("ola")) {
                    apresentou = true;
                    situacao = "conectado por " + via;
                    Arquivos.manter(true);                    // o celular pode enviar a qualquer momento
                } else if (tipo.equals("ping")) mandar(new JSONObject().put("tipo", "pong"));
                else if (tipo.equals("msg") && apresentou) guardar(id, o);
                else if (tipo.equals("enviada")) marcar(id, o.optBoolean("ok") ? "Enviada" : "Não enviada");
                else if (tipo.equals("removida")) synchronized (mensagens) { mensagens.remove(id); }
            }
        } catch (Exception fim) {
            situacao = "procurando o celular";
        } finally {
            ligacao = null;
            saidaAtual = null;
            Arquivos.manter(false);
        }
        return respondeu;
    }

    private static void guardar(String id, JSONObject o) throws Exception {
        o.remove("foto");
        o.put("recebida", System.currentTimeMillis());
        synchronized (mensagens) {
            mensagens.remove(id);
            mensagens.put(id, o);
            while (mensagens.size() > 20) {
                Map.Entry<String, JSONObject> velha = mensagens.entrySet().iterator().next();
                mensagens.remove(velha.getKey());
            }
        }
    }

    private static String linha(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0 || b.size() >= LIMITE) throw new IOException("fim");
            b.write(c);
        }
        return b.toString("UTF-8");
    }
}
