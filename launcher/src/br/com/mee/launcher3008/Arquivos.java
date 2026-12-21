package br.com.mee.launcher3008;

import android.content.Context;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * Troca de arquivos pela rede local: o celular ou o PC abre o endereço no navegador, digita a senha
 * mostrada na tela e envia ou baixa arquivos da pasta Download. Só liga quando a tela de arquivos pede.
 */
final class Arquivos {
    static final int PORTA = 8390;
    private static boolean comCelular, naTela;
    private static ServerSocket servidor;
    private static String senha = "";
    private static int erros;
    private static volatile String ultimo = "";

    static File pasta() {
        return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
    }

    static synchronized String senha() { return senha; }

    static synchronized void manter(boolean sim) {
        comCelular = sim;
        if (!sim && !naTela) desligar();
    }

    static synchronized void tela(boolean aberta) {
        naTela = aberta;
        if (!aberta && !comCelular) desligar();
    }

    static synchronized void ligar(Context contexto) {
        if (servidor != null) return;
        final Context app = contexto.getApplicationContext();
        try {
            final ServerSocket s = new ServerSocket(PORTA);
            servidor = s;
            senha = String.format(Locale.US, "%06d", new SecureRandom().nextInt(1000000));
            erros = 0;
            new Thread() {
                public void run() {
                    while (!s.isClosed()) {
                        try {
                            final Socket c = s.accept();
                            InetAddress de = c.getInetAddress();
                            if (!de.isSiteLocalAddress() && !de.isLoopbackAddress()) { c.close(); continue; }
                            new Thread() {
                                public void run() { atender(app, c); }
                            }.start();
                        } catch (IOException fim) { /* servidor fechado */ }
                    }
                }
            }.start();
        } catch (IOException ocupada) {
            servidor = null;
        }
    }

    static synchronized void desligar() {
        if (servidor != null) try { servidor.close(); } catch (IOException e) { /* já fechado */ }
        servidor = null;
    }

    /** o que a tela da central mostra */
    static synchronized String estado() {
        try {
            JSONObject j = new JSONObject().put("ligado", servidor != null).put("senha", senha).put("ultimo", ultimo)
                    .put("arquivos", lista());
            String ip = ip();
            if (servidor != null && ip != null) j.put("endereco", "http://" + ip + ":" + PORTA);
            return j.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    static String ip() {
        try {
            String achado = null;
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        if (n.getName().startsWith("wlan") || n.getName().startsWith("ap")) return a.getHostAddress();
                        achado = a.getHostAddress();
                    }
            }
            return achado;
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONArray lista() throws Exception {
        File[] todos = pasta().listFiles();
        JSONArray a = new JSONArray();
        if (todos == null) return a;
        Arrays.sort(todos, new Comparator<File>() {
            public int compare(File x, File y) { return Long.compare(y.lastModified(), x.lastModified()); }
        });
        for (File f : todos)
            if (f.isFile() && !f.getName().startsWith(".") && a.length() < 60)
                a.put(new JSONObject().put("nome", f.getName()).put("tamanho", f.length()));
        return a;
    }

    private static void atender(Context app, Socket c) {
        try (Socket s = c) {
            s.setSoTimeout(30000);
            InputStream entrada = s.getInputStream();
            OutputStream saida = s.getOutputStream();
            String[] pedido = linha(entrada).split(" ");
            if (pedido.length < 2) return;
            long tamanho = -1;
            String dada = "";
            for (String l; !(l = linha(entrada)).isEmpty(); ) {
                int dois = l.indexOf(':');
                if (dois < 0) continue;
                String chave = l.substring(0, dois).trim().toLowerCase(Locale.US), valor = l.substring(dois + 1).trim();
                if (chave.equals("content-length")) tamanho = Long.parseLong(valor);
                if (chave.equals("x-senha")) dada = valor;
            }
            String caminho = pedido[1], nome = "";
            int q = caminho.indexOf('?');
            if (q >= 0) {
                for (String par : caminho.substring(q + 1).split("&")) {
                    if (par.startsWith("n=")) nome = URLDecoder.decode(par.substring(2), "UTF-8");
                    if (par.startsWith("s=")) dada = par.substring(2);
                }
                caminho = caminho.substring(0, q);
            }
            if (caminho.equals("/")) {
                try (InputStream pagina = app.getAssets().open("arquivos.html")) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    copiar(pagina, b, Long.MAX_VALUE);
                    responder(saida, "200 OK", "text/html; charset=utf-8", b.toByteArray());
                }
                return;
            }
            synchronized (Arquivos.class) {
                if (!senha.equals(dada)) {
                    if (++erros >= 10) desligar();            // trava quem tenta adivinhar
                    responder(saida, "403 Forbidden", "text/plain", "senha".getBytes("UTF-8"));
                    return;
                }
            }
            nome = nome.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_");
            while (nome.startsWith(".")) nome = nome.substring(1);
            if (caminho.equals("/lista")) {
                responder(saida, "200 OK", "application/json; charset=utf-8", lista().toString().getBytes("UTF-8"));
            } else if (caminho.equals("/baixar") && !nome.isEmpty() && new File(pasta(), nome).isFile()) {
                File f = new File(pasta(), nome);
                saida.write(("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: " + f.length()
                        + "\r\nContent-Disposition: attachment; filename*=UTF-8''" + URLEncoder.encode(nome, "UTF-8").replace("+", "%20")
                        + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                try (InputStream in = new FileInputStream(f)) { copiar(in, saida, f.length()); }
            } else if (caminho.equals("/enviar") && pedido[0].equals("POST") && !nome.isEmpty() && tamanho >= 0) {
                File destino = livre(nome), parcial = new File(pasta(), "." + destino.getName() + ".parte");
                pasta().mkdirs();
                long feito;
                try (OutputStream o = new FileOutputStream(parcial)) { feito = copiar(entrada, o, tamanho); }
                if (feito == tamanho && parcial.renameTo(destino)) {
                    ultimo = destino.getName();
                    responder(saida, "200 OK", "text/plain", "ok".getBytes("UTF-8"));
                } else {
                    parcial.delete();                          // envio pela metade não fica
                    responder(saida, "500 Error", "text/plain", "falhou".getBytes("UTF-8"));
                }
            } else {
                responder(saida, "404 Not Found", "text/plain", "nada".getBytes("UTF-8"));
            }
        } catch (Exception e) {
            android.util.Log.w("MEE3008", "arquivos: " + e);
        }
    }

    /** nunca sobrescreve: repete o nome com (1), (2)... */
    private static File livre(String nome) {
        File f = new File(pasta(), nome);
        int ponto = nome.lastIndexOf('.');
        String base = ponto > 0 ? nome.substring(0, ponto) : nome, fim = ponto > 0 ? nome.substring(ponto) : "";
        for (int i = 1; f.exists(); i++) f = new File(pasta(), base + " (" + i + ")" + fim);
        return f;
    }

    private static String linha(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int c; (c = in.read()) >= 0 && c != '\n'; ) {
            if (b.size() > 4096) throw new IOException("linha longa");
            if (c != '\r') b.write(c);
        }
        return b.toString("UTF-8");
    }

    private static long copiar(InputStream de, OutputStream para, long total) throws IOException {
        byte[] bloco = new byte[1 << 16];
        long feito = 0;
        for (int n; feito < total && (n = de.read(bloco, 0, (int) Math.min(bloco.length, total - feito))) > 0; feito += n)
            para.write(bloco, 0, n);
        return feito;
    }

    private static void responder(OutputStream s, String estado, String tipo, byte[] corpo) throws IOException {
        s.write(("HTTP/1.1 " + estado + "\r\nContent-Type: " + tipo + "\r\nContent-Length: " + corpo.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        s.write(corpo);
        s.flush();
    }
}
