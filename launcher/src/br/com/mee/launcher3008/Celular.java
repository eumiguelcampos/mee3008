package br.com.mee.launcher3008;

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
import java.net.Socket;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lado da central no companion: liga no celular pela rede local (porta 8377), uma linha JSON por evento.
 * Só liga com "Mensagens" ativado pelo usuário. As conversas ficam só na memória.
 */
final class Celular {
    private static final int PORTA = 8377, LIMITE = 65536;
    private static Context app;
    private static volatile Socket ligacao;
    private static volatile String situacao = "desligado";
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

    /** código e endereço digitados na tela; endereço vazio = o roteador da rede (ponto de acesso do celular) */
    static void configurar(boolean ligado, String codigo, String endereco) {
        if (app == null) return;
        prefs().edit().putBoolean("msgLigado", ligado).putString("msgCodigo", codigo.trim())
                .putString("msgEndereco", endereco.trim()).putBoolean("msgRecusado", false).apply();
        if (!ligado) synchronized (mensagens) { mensagens.clear(); }
        fechar();
        synchronized (Celular.class) { Celular.class.notifyAll(); }
    }

    static String estado() {
        if (app == null) return "{}";
        try {
            JSONArray a = new JSONArray();
            synchronized (mensagens) { for (JSONObject m : mensagens.values()) a.put(m); }
            SharedPreferences p = prefs();
            return new JSONObject().put("ligado", p.getBoolean("msgLigado", false)).put("codigo", p.getString("msgCodigo", ""))
                    .put("endereco", p.getString("msgEndereco", "")).put("situacao", situacao).put("mensagens", a).toString();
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
        Socket s = ligacao;
        if (s == null) throw new IOException("sem celular");
        OutputStream saida = s.getOutputStream();
        saida.write((o.toString() + "\n").getBytes("UTF-8"));
        saida.flush();
    }

    private static void fechar() {
        Socket s = ligacao;
        if (s != null) try { s.close(); } catch (IOException e) { /* já fechado */ }
    }

    private static String roteador() {
        WifiManager w = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
        DhcpInfo d = w == null ? null : w.getDhcpInfo();
        if (d == null || d.gateway == 0) return null;
        int g = d.gateway;
        return (g & 255) + "." + (g >> 8 & 255) + "." + (g >> 16 & 255) + "." + (g >> 24 & 255);
    }

    private static void laco() {
        while (true) {
            SharedPreferences p = prefs();
            String codigo = p.getString("msgCodigo", ""), endereco = p.getString("msgEndereco", "");
            if (!p.getBoolean("msgLigado", false)) situacao = "desligado";
            else if (codigo.isEmpty()) situacao = "falta o código";
            else if (p.getBoolean("msgRecusado", false)) situacao = "código recusado";
            else conversar(endereco.isEmpty() ? roteador() : endereco, codigo);
            synchronized (Celular.class) {
                try { Celular.class.wait(5000); } catch (InterruptedException e) { return; }
            }
        }
    }

    private static void conversar(String endereco, String codigo) {
        if (endereco == null) { situacao = "sem Wi-Fi"; return; }
        boolean conectou = false, apresentou = false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(endereco, PORTA), 4000);
            s.setSoTimeout(30000);
            conectou = true;
            ligacao = s;
            mandar(new JSONObject().put("tipo", "ola").put("versao", 1).put("codigo", codigo));
            InputStream entrada = s.getInputStream();
            while (true) {
                JSONObject o = new JSONObject(linha(entrada));
                String tipo = o.optString("tipo"), id = o.optString("id");
                if (tipo.equals("ola")) { apresentou = true; situacao = "conectado"; }
                else if (tipo.equals("ping")) mandar(new JSONObject().put("tipo", "pong"));
                else if (tipo.equals("msg") && apresentou) guardar(id, o);
                else if (tipo.equals("enviada")) marcar(id, o.optBoolean("ok") ? "Enviada" : "Não enviada");
                else if (tipo.equals("removida")) synchronized (mensagens) { mensagens.remove(id); }
            }
        } catch (Exception fim) {
            // o celular desliga quem manda o código errado; não insistir, senão ele para de escutar
            if (conectou && !apresentou) prefs().edit().putBoolean("msgRecusado", true).apply();
            situacao = conectou ? "desconectado" : "procurando o celular";
        } finally {
            ligacao = null;
        }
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
