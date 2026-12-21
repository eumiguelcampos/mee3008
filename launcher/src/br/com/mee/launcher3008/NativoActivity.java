package br.com.mee.launcher3008;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Amostra nativa da tela inicial e da barra, para comparar com a versão web. Desenho direto no Canvas,
 * em 1024 de largura lógica. Os botões da barra abrem as telas que já existem.
 */
public class NativoActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(new Intent(this, Carro.class));
        else startService(new Intent(this, Carro.class));
        setContentView(new Tela());
    }

    private final class Tela extends View {
        private static final int COR = 0xffff4a22, COR2 = 0xffc81d0c;
        private final String[] nomes = { "Apps", "Navegação", "Música", "Trip/Consumo", "Carro", "Telefone" };
        private final String[] telas = { "apps", "nav", "musica", "trip", "carro", "fone" };
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Typeface fina = Typeface.create("sans-serif-light", Typeface.NORMAL);
        private final Bitmap papel = imagem("fotos/papel/piso.jpg"), carro = imagem("fotos/angulo-fechado.png"),
                emblema = imagem("fotos/emblema-3008.png");
        private final Handler fila = new Handler();
        private float escala = 1, altura = 552;
        private int apertado = -1;
        private String hora = "--:--", temp = "--°C", trip = "--", consumo = "--";

        private final Runnable atualizar = new Runnable() {
            public void run() {
                ler();
                fila.postDelayed(this, 1000);
            }
        };

        Tela() {
            super(NativoActivity.this);
        }

        private Bitmap imagem(String caminho) {
            try (InputStream in = getAssets().open(caminho)) {
                return BitmapFactory.decodeStream(in);
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            atualizar.run();
        }

        @Override
        protected void onDetachedFromWindow() {
            fila.removeCallbacks(atualizar);
            super.onDetachedFromWindow();
        }

        /** só redesenha quando algum texto muda */
        private void ler() {
            String h = new SimpleDateFormat("HH:mm", Locale.US).format(new Date()), t = "--°C", a = "--", c = "--";
            try {
                JSONObject estado = new JSONObject(Carro.json());
                if (estado.has("temp")) t = Math.round(estado.getDouble("temp")) + "°C";
                JSONObject v = new JSONObject(getSharedPreferences("mee", 0).getString("trip", "{}"));
                if (v.has("tripA")) a = String.format(new Locale("pt", "BR"), "%,.1f", v.getDouble("tripA"));
                if (v.optDouble("consumoA", 0) > 0) c = String.format(new Locale("pt", "BR"), "%.1f", 100 / v.getDouble("consumoA"));
            } catch (Exception e) { /* sem dado */ }
            if (h.equals(hora) && t.equals(temp) && a.equals(trip) && c.equals(consumo)) return;
            hora = h; temp = t; trip = a; consumo = c;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int aw, int ah) {
            escala = w / 1024f;
            altura = h / escala;
        }

        private void texto(Canvas c, String s, float x, float y, float tamanho, int cor, Paint.Align lado) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(cor);
            p.setTextSize(tamanho);
            p.setTextAlign(lado);
            c.drawText(s, x, y, p);
        }

        private RectF botao(int i) {
            float largura = (932 - 5 * 4) / 6f, x = 46 + i * (largura + 4);
            return new RectF(x, altura - 98, x + largura, altura - 14);
        }

        /** uma faixa que some nas pontas, com a cor de destaque no meio */
        private void linha(Canvas c, float y) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(40, 0, 984, 0, new int[] { 0, 0x26ffffff, COR, 0x26ffffff, 0 },
                    new float[] { 0, .23f, .5f, .77f, 1 }, Shader.TileMode.CLAMP));
            c.drawRect(0, y, 1024, y + 2, p);
            p.setShader(null);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.scale(escala, escala);
            c.drawColor(0xff08090a);
            p.setShader(null);
            p.setColor(0xffffffff);
            p.setStyle(Paint.Style.FILL);
            if (papel != null) c.drawBitmap(papel, null, new RectF(0, -51, 1024, -51 + 1024f * papel.getHeight() / papel.getWidth()), p);
            // o mesmo tamanho da versão web: 640x410 reduzido a 73,6% em torno de (512, 243)
            if (carro != null) c.drawBitmap(carro, null, new RectF(276.5f, 124.5f, 747.5f, 426.3f), p);
            float base = altura - 104;
            if (emblema != null) c.drawBitmap(emblema, null,
                    new RectF(828, base - 14 - 150f * emblema.getHeight() / emblema.getWidth(), 978, base - 14), p);

            // barra de cima
            p.setShader(new LinearGradient(0, 0, 0, 48, 0xff151619, 0xff060607, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 1024, 48, p);
            linha(c, 46);
            p.setTypeface(fina);
            texto(c, hora, 24, 34, 27, 0xffffffff, Paint.Align.LEFT);
            texto(c, temp, 132, 33, 23, 0xffffffff, Paint.Align.LEFT);
            engrenagem(c, 976, 24);

            // trip e consumo
            texto(c, "Trip A", 46, 100, 15, 0xffc9cbd0, Paint.Align.LEFT);
            texto(c, trip, 46, 136, 34, 0xffffffff, Paint.Align.LEFT);
            float fim = 46 + p.measureText(trip);
            texto(c, "km", fim + 6, 136, 18, 0xffd5d7da, Paint.Align.LEFT);
            texto(c, "Consumo médio", 978, 100, 15, 0xffc9cbd0, Paint.Align.RIGHT);
            texto(c, "km/l", 978, 136, 18, 0xffd5d7da, Paint.Align.RIGHT);
            float unidade = p.measureText("km/l");
            texto(c, consumo, 972 - unidade, 136, 34, 0xffffffff, Paint.Align.RIGHT);
            p.setTypeface(Typeface.DEFAULT);

            for (int i = 0; i < 6; i++) desenharBotao(c, i);
            texto(c, "Desenvolvido por mee Automation · nativo", 512, altura - 3, 10, 0xff8d9096, Paint.Align.CENTER);
        }

        private void desenharBotao(Canvas c, int i) {
            RectF r = botao(i);
            boolean on = i == apertado;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    on ? new int[] { 0xff4a3331, 0xff2a1716, 0xff140807, 0xff4d120a } : new int[] { 0xff4a4c51, 0xff26282b, 0xff0e0f11, 0xff17181b },
                    new float[] { 0, .46f, .5f, 1 }, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, 12, 12, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1);
            p.setColor(0xff6b6e74);
            c.drawRoundRect(r, 12, 12, p);
            if (on) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(COR2);
                c.drawRect(r.left + 2, r.bottom - 7, r.right - 2, r.bottom - 1, p);
                p.setColor(COR);
                c.drawRect(r.left + 2, r.bottom - 4, r.right - 2, r.bottom - 1, p);
            }
            icone(c, i, r.centerX() - 17, r.top + 13);
            texto(c, nomes[i], r.centerX(), r.bottom - 17, 18, 0xffffffff, Paint.Align.CENTER);
        }

        private void traco() {
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.7f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(0xffffffff);
        }

        private void engrenagem(Canvas c, float x, float y) {
            traco();
            c.drawCircle(x, y, 3.5f, p);
            c.drawCircle(x, y, 7.5f, p);
            for (int a = 0; a < 8; a++) {
                double g = a * Math.PI / 4;
                c.drawLine(x + (float) Math.cos(g) * 7.5f, y + (float) Math.sin(g) * 7.5f,
                        x + (float) Math.cos(g) * 11, y + (float) Math.sin(g) * 11, p);
            }
        }

        /** os mesmos desenhos da barra web, numa grade de 24 */
        private void icone(Canvas c, int i, float x, float y) {
            traco();
            c.save();
            c.translate(x, y);
            c.scale(34 / 24f, 34 / 24f);
            p.setStrokeWidth(1.5f);
            Path d = new Path();
            if (i == 0) {
                for (int k = 0; k < 4; k++) {
                    float a = k % 2 * 11 + 3, b = k / 2 * 11 + 3;
                    c.drawRoundRect(new RectF(a, b, a + 7, b + 7), 1.5f, 1.5f, p);
                }
            } else if (i == 1) {
                d.moveTo(12, 3); d.lineTo(19, 20); d.lineTo(12, 16); d.lineTo(5, 20); d.close();
            } else if (i == 2) {
                d.moveTo(9, 18); d.lineTo(9, 5); d.lineTo(20, 3); d.lineTo(20, 16);
                c.drawCircle(6.5f, 18, 2.5f, p);
                c.drawCircle(17.5f, 16, 2.5f, p);
            } else if (i == 3) {
                d.moveTo(5, 21); d.lineTo(5, 5); d.quadTo(5, 3, 7, 3); d.lineTo(12, 3); d.quadTo(14, 3, 14, 5); d.lineTo(14, 21);
                d.moveTo(3, 21); d.lineTo(16, 21);
                d.addRect(7.5f, 6.5f, 11.5f, 10.5f, Path.Direction.CW);
                d.moveTo(14, 10); d.lineTo(16, 10); d.quadTo(17, 10, 17, 11); d.lineTo(17, 17); d.quadTo(17, 19, 18.5f, 19);
                d.quadTo(20, 19, 20, 17); d.lineTo(20, 8); d.lineTo(17, 5);
            } else if (i == 4) {
                d.moveTo(3, 16); d.lineTo(3, 12); d.lineTo(5, 7); d.quadTo(6, 5, 8, 5); d.lineTo(16, 5); d.quadTo(18, 5, 19, 7);
                d.lineTo(21, 12); d.lineTo(21, 16); d.close();
                d.moveTo(5, 12); d.lineTo(19, 12);
                d.moveTo(5, 16); d.lineTo(5, 19);
                d.moveTo(19, 16); d.lineTo(19, 19);
                c.drawCircle(7.5f, 14, .6f, p);
                c.drawCircle(16.5f, 14, .6f, p);
            } else {
                d.moveTo(6, 3); d.lineTo(9, 8); d.lineTo(7, 10); d.quadTo(9, 15, 14, 17); d.lineTo(16, 15); d.lineTo(21, 18);
                d.quadTo(20, 22, 17, 21); d.cubicTo(9, 20, 4, 15, 3, 7); d.quadTo(3, 4, 6, 3);
            }
            c.drawPath(d, p);
            c.restore();
        }

        private int em(MotionEvent e) {
            float x = e.getX() / escala, y = e.getY() / escala;
            for (int i = 0; i < 6; i++) if (botao(i).contains(x, y)) return i;
            return -1;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int i = em(e), antes = apertado;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) apertado = i;
            else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                if (i >= 0 && i == apertado)
                    startActivity(new Intent(NativoActivity.this, MainActivity.class).putExtra("tela", telas[i])
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                apertado = -1;
            } else if (e.getActionMasked() == MotionEvent.ACTION_CANCEL || i != apertado) apertado = -1;
            if (antes != apertado) invalidate();
            return true;
        }
    }
}
