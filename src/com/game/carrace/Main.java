package com.game.carrace;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class Main extends Activity {
    private GameView gameView;
    private SharedPreferences prefs;
    private int highScore = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("car_race", Context.MODE_PRIVATE);
        highScore = prefs.getInt("highscore", 0);
        gameView = new GameView(this);
        setContentView(gameView);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (gameView != null) gameView.pause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (gameView != null) gameView.resume();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (gameView != null) gameView.stop();
    }

    public int getHighScore() { return highScore; }
    public void saveHighScore(int s) {
        if (s > highScore) {
            highScore = s;
            prefs.edit().putInt("highscore", highScore).apply();
        }
    }

    private void vibrate(long ms) {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(ms);
            }
        } catch (Exception ignored) {}
    }

    class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
        private SurfaceHolder holder;
        private Thread thread;
        private boolean running = false;
        private boolean paused = false;

        private int screenW, screenH;
        private Random rand = new Random();

        private static final int STATE_MENU = 0;
        private static final int STATE_PLAY = 1;
        private static final int STATE_OVER = 2;
        private int state = STATE_MENU;

        private float playerX, playerY, playerW, playerH;
        private int lane = 1;
        private float targetX;
        private float speed = 10f;
        private float baseSpeed = 10f;
        private float score = 0;
        private int coins = 0;
        private float difficulty = 1f;
        private float distance = 0;

        private List<Car> enemies = new ArrayList<>();
        private List<Coin> coinList = new ArrayList<>();
        private List<Particle> particles = new ArrayList<>();

        private long lastSpawn = 0;
        private long lastCoin = 0;

        private float roadOffset = 0;
        private float skyOffset = 0;

        private Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Typeface bold = Typeface.DEFAULT_BOLD;

        private float touchStartX, touchStartY;
        private long touchStartT;
        private boolean dragging = false;

        private long lastFrame = 0;

        public GameView(Context c) {
            super(c);
            holder = getHolder();
            holder.addCallback(this);
            setFocusable(true);
        }

        @Override
        public void surfaceCreated(SurfaceHolder h) {
            screenW = getWidth();
            screenH = getHeight();
            initGame();
            running = true;
            thread = new Thread(this);
            thread.start();
        }

        @Override
        public void surfaceChanged(SurfaceHolder h, int f, int w, int ht) {
            screenW = w; screenH = ht;
        }

        @Override
        public void surfaceDestroyed(SurfaceHolder h) {
            stop();
        }

        private void initGame() {
            playerW = screenW * 0.10f;
            playerH = screenH * 0.14f;
            lane = 1;
            playerX = laneX(1);
            playerY = screenH * 0.75f;
            targetX = playerX;
            speed = baseSpeed;
            score = 0;
            coins = 0;
            distance = 0;
            difficulty = 1f;
            enemies.clear();
            coinList.clear();
            particles.clear();
            roadOffset = 0;
            lastSpawn = System.currentTimeMillis();
            lastCoin = System.currentTimeMillis();
        }

        private float laneX(int l) {
            float laneW = screenW / 3f;
            return laneW * l + laneW/2f - playerW/2f;
        }

        @Override
        public void run() {
            lastFrame = System.currentTimeMillis();
            while (running) {
                if (!paused) {
                    long now = System.currentTimeMillis();
                    float dt = (now - lastFrame) / 16.67f;
                    if (dt > 3) dt = 3;
                    lastFrame = now;
                    update(dt);
                } else {
                    lastFrame = System.currentTimeMillis();
                }
                draw();
                try { Thread.sleep(16); } catch (InterruptedException e) { }
            }
        }

        private void update(float dt) {
            if (state != STATE_PLAY) return;

            difficulty = 1f + distance / 3000f;
            speed = baseSpeed + difficulty * 3f;

            playerX += (targetX - playerX) * 0.22f * dt;
            if (Math.abs(targetX - playerX) < 1) playerX = targetX;

            roadOffset += speed * dt * 4f;
            if (roadOffset > 80) roadOffset -= 80;
            skyOffset += speed * dt * 0.5f;
            if (skyOffset > screenH) skyOffset -= screenH;

            long now = System.currentTimeMillis();
            long spawnInterval = (long)(700 / difficulty);
            if (now - lastSpawn > spawnInterval) {
                lastSpawn = now;
                int l = rand.nextInt(3);
                float ey = -playerH * 1.2f;
                int colorType = rand.nextInt(4);
                enemies.add(new Car(laneX(l), ey, playerW * 0.95f, playerH * 1.1f, l, colorType));
            }

            if (now - lastCoin > 500) {
                lastCoin = now;
                if (rand.nextFloat() < 0.6f) {
                    int l = rand.nextInt(3);
                    coinList.add(new Coin(laneX(l) + playerW/2f - 14, -20, 14));
                }
            }

            for (Car e : enemies) {
                e.y += speed * dt * 3.5f;
            }
            for (Coin c : coinList) {
                c.y += speed * dt * 3.5f;
            }

            RectF playerRect = new RectF(playerX, playerY, playerX+playerW, playerY+playerH);
            for (Car e : enemies) {
                RectF er = new RectF(e.x, e.y, e.x+e.w, e.y+e.h);
                if (RectF.intersects(playerRect, er)) {
                    gameOver();
                    return;
                }
            }
            List<Coin> toRemove = new ArrayList<>();
            for (Coin c : coinList) {
                RectF cr = new RectF(c.x-c.r, c.y-c.r, c.x+c.r, c.y+c.r);
                if (RectF.intersects(playerRect, cr)) {
                    coins++;
                    score += 80;
                    toRemove.add(c);
                    spawnParticles(c.x, c.y, Color.YELLOW);
                    vibrate(25);
                }
            }
            coinList.removeAll(toRemove);

            List<Car> eRemove = new ArrayList<>();
            for (Car e : enemies) {
                if (e.y > screenH + 50) {
                    eRemove.add(e);
                    score += 15;
                }
            }
            enemies.removeAll(eRemove);

            List<Particle> pRemove = new ArrayList<>();
            for (Particle p : particles) {
                p.x += p.vx * dt;
                p.y += p.vy * dt;
                p.vy += 0.4f * dt;
                p.life -= dt * 0.04f;
                if (p.life <= 0) pRemove.add(p);
            }
            particles.removeAll(pRemove);

            distance += speed * dt;
            score += dt * 0.8f;
        }

        private void gameOver() {
            state = STATE_OVER;
            saveHighScore((int)score);
            vibrate(250);
            spawnParticles(playerX + playerW/2, playerY + playerH/2, Color.RED);
        }

        private void spawnParticles(float x, float y, int color) {
            for (int i = 0; i < 16; i++) {
                float a = (float)(Math.random() * Math.PI * 2);
                float sp = 2.5f + (float)Math.random() * 5f;
                particles.add(new Particle(x, y, (float)Math.cos(a)*sp, (float)Math.sin(a)*sp, color, 1f));
            }
        }

        private void draw() {
            if (!holder.getSurface().isValid()) return;
            Canvas c = holder.lockCanvas();
            if (c == null) return;
            try {
                LinearGradient sky = new LinearGradient(0, 0, 0, screenH * 0.35f, Color.parseColor("#87ceeb"), Color.parseColor("#e0f4ff"), Shader.TileMode.CLAMP);
                paint.setShader(sky);
                c.drawRect(0, 0, screenW, screenH * 0.35f, paint);
                paint.setShader(null);

                LinearGradient ground = new LinearGradient(0, screenH * 0.35f, 0, screenH, Color.parseColor("#4a4a4a"), Color.parseColor("#2a2a2a"), Shader.TileMode.CLAMP);
                paint.setShader(ground);
                c.drawRect(0, screenH * 0.35f, screenW, screenH, paint);
                paint.setShader(null);

                float roadTop = screenH * 0.35f;
                float roadH = screenH - roadTop;
                paint.setColor(Color.parseColor("#333333"));
                c.drawRect(0, roadTop, screenW, screenH, paint);

                paint.setColor(Color.parseColor("#ffffff"));
                paint.setStrokeWidth(4);
                c.drawLine(0, roadTop, screenW, roadTop, paint);

                for (int i = 1; i < 3; i++) {
                    float x = screenW / 3f * i;
                    paint.setColor(Color.parseColor("#ffffff"));
                    paint.setStrokeWidth(6);
                    for (float y = roadOffset; y < screenH; y += 80) {
                        c.drawLine(x, y, x, y + 40, paint);
                    }
                }

                paint.setColor(Color.parseColor("#ffcc00"));
                paint.setStrokeWidth(4);
                c.drawLine(0, screenH * 0.98f, screenW, screenH * 0.98f, paint);

                for (Car e : enemies) {
                    drawCar(c, e.x, e.y, e.w, e.h, e.colorType, false);
                }

                for (Coin cn : coinList) {
                    RadialGradient cg = new RadialGradient(cn.x, cn.y, cn.r, Color.parseColor("#ffdd00"), Color.parseColor("#aa7700"), Shader.TileMode.CLAMP);
                    paint.setShader(cg);
                    c.drawCircle(cn.x, cn.y, cn.r, paint);
                    paint.setShader(null);
                    paint.setColor(Color.WHITE);
                    paint.setTextSize(cn.r * 1.2f);
                    paint.setTypeface(bold);
                    c.drawText("$", cn.x - cn.r*0.4f, cn.y + cn.r*0.4f, paint);
                }

                drawCar(c, playerX, playerY, playerW, playerH, 0, true);

                for (Particle p : particles) {
                    paint.setColor(p.color);
                    paint.setAlpha((int)(p.life * 255));
                    c.drawCircle(p.x, p.y, 5 * p.life + 1, paint);
                }
                paint.setAlpha(255);

                textPaint.setColor(Color.WHITE);
                textPaint.setTypeface(bold);
                textPaint.setTextSize(screenW * 0.05f);
                c.drawText("النقاط: " + (int)score, 20, screenH * 0.06f, textPaint);
                c.drawText("العملات: " + coins, 20, screenH * 0.11f, textPaint);
                c.drawText("أفضل: " + getHighScore(), 20, screenH * 0.16f, textPaint);
                c.drawText("السرعة: " + String.format("%.1f", speed), 20, screenH * 0.21f, textPaint);

                if (state == STATE_MENU) {
                    paint.setColor(Color.parseColor("#aa000000"));
                    c.drawRect(0, 0, screenW, screenH, paint);
                    textPaint.setTextSize(screenW * 0.09f);
                    textPaint.setColor(Color.parseColor("#ffcc00"));
                    String t = "سباق سيارات";
                    c.drawText(t, screenW/2f - textPaint.measureText(t)/2, screenH*0.35f, textPaint);
                    textPaint.setTextSize(screenW * 0.045f);
                    textPaint.setColor(Color.WHITE);
                    String s = "اسحب يمين/يسار للتبديل بين المسارات";
                    c.drawText(s, screenW/2f - textPaint.measureText(s)/2, screenH*0.48f, textPaint);
                    s = "تجنب السيارات · اجمع العملات";
                    c.drawText(s, screenW/2f - textPaint.measureText(s)/2, screenH*0.55f, textPaint);
                    textPaint.setTextSize(screenW * 0.06f);
                    textPaint.setColor(Color.parseColor("#00ff88"));
                    s = "اضغط للبدء";
                    c.drawText(s, screenW/2f - textPaint.measureText(s)/2, screenH*0.7f, textPaint);
                } else if (state == STATE_OVER) {
                    paint.setColor(Color.parseColor("#bb000000"));
                    c.drawRect(0, 0, screenW, screenH, paint);
                    textPaint.setTextSize(screenW * 0.09f);
                    textPaint.setColor(Color.parseColor("#ff4444"));
                    String t = "انتهت السباق";
                    c.drawText(t, screenW/2f - textPaint.measureText(t)/2, screenH*0.35f, textPaint);
                    textPaint.setTextSize(screenW * 0.06f);
                    textPaint.setColor(Color.WHITE);
                    String s = "النقاط: " + (int)score;
                    c.drawText(s, screenW/2f - textPaint.measureText(s)/2, screenH*0.48f, textPaint);
                    s = "أفضل: " + getHighScore();
                    c.drawText(s, screenW/2f - textPaint.measureText(s)/2, screenH*0.56f, textPaint);
                    s = "المسافة: " + (int)distance;
                    c.drawText(s, screenW/2f - textPaint.measureText(s)/2, screenH*0.64f, textPaint);
                    textPaint.setColor(Color.parseColor("#00ff88"));
                    s = "اضغط لإعادة";
                    c.drawText(s, screenW/2f - textPaint.measureText(s)/2, screenH*0.75f, textPaint);
                }
            } finally {
                holder.unlockCanvasAndPost(c);
            }
        }

        private void drawCar(Canvas c, float x, float y, float w, float h, int colorType, boolean player) {
            int[] colors = {
                Color.parseColor("#ff3333"), Color.parseColor("#3366ff"),
                Color.parseColor("#ffaa00"), Color.parseColor("#00cc66")
            };
            int base = player ? Color.parseColor("#00ccff") : colors[colorType % colors.length];
            int dark = Color.parseColor("#004488");
            if (!player) dark = Color.parseColor("#222222");

            LinearGradient body = new LinearGradient(x, y, x + w, y + h, base, dark, Shader.TileMode.CLAMP);
            paint.setShader(body);
            c.drawRoundRect(new RectF(x, y, x + w, y + h), w * 0.15f, w * 0.15f, paint);
            paint.setShader(null);

            paint.setColor(Color.parseColor("#111111"));
            float ww = w * 0.22f;
            float wh = h * 0.25f;
            c.drawRoundRect(new RectF(x + w*0.12f, y + h*0.18f, x + w*0.12f + ww, y + h*0.18f + wh), 4, 4, paint);
            c.drawRoundRect(new RectF(x + w*0.66f, y + h*0.18f, x + w*0.66f + ww, y + h*0.18f + wh), 4, 4, paint);

            paint.setColor(Color.parseColor("#ffff99"));
            c.drawCircle(x + w*0.2f, y + h*0.05f, w*0.06f, paint);
            c.drawCircle(x + w*0.8f, y + h*0.05f, w*0.06f, paint);

            paint.setColor(Color.parseColor("#ff3333"));
            c.drawCircle(x + w*0.2f, y + h*0.95f, w*0.06f, paint);
            c.drawCircle(x + w*0.8f, y + h*0.95f, w*0.06f, paint);

            paint.setColor(Color.parseColor("#222222"));
            float tw = w * 0.18f;
            float th = h * 0.2f;
            c.drawRoundRect(new RectF(x - tw*0.3f, y + h*0.15f, x - tw*0.3f + tw, y + h*0.15f + th), 4,4,paint);
            c.drawRoundRect(new RectF(x + w - tw*0.7f, y + h*0.15f, x + w - tw*0.7f + tw, y + h*0.15f + th), 4,4,paint);
            c.drawRoundRect(new RectF(x - tw*0.3f, y + h*0.65f, x - tw*0.3f + tw, y + h*0.65f + th), 4,4,paint);
            c.drawRoundRect(new RectF(x + w - tw*0.7f, y + h*0.65f, x + w - tw*0.7f + tw, y + h*0.65f + th), 4,4,paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                touchStartX = e.getX();
                touchStartY = e.getY();
                touchStartT = System.currentTimeMillis();
                dragging = true;
                if (state == STATE_MENU || state == STATE_OVER) {
                    if (state == STATE_OVER) initGame();
                    state = STATE_PLAY;
                }
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP && dragging) {
                dragging = false;
                float dx = e.getX() - touchStartX;
                float dy = e.getY() - touchStartY;
                if (state == STATE_PLAY) {
                    if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 40) {
                        if (dx > 0 && lane < 2) { lane++; targetX = laneX(lane); vibrate(30); }
                        else if (dx < 0 && lane > 0) { lane--; targetX = laneX(lane); vibrate(30); }
                    }
                }
                return true;
            }
            return true;
        }

        public void pause() { paused = true; }
        public void resume() { paused = false; lastFrame = System.currentTimeMillis(); }
        public void stop() { running = false; try { if (thread != null) thread.join(); } catch (Exception ignored) {} }

        class Car {
            float x, y, w, h; int lane, colorType;
            Car(float x, float y, float w, float h, int lane, int colorType) {
                this.x=x; this.y=y; this.w=w; this.h=h; this.lane=lane; this.colorType=colorType;
            }
        }
        class Coin { float x, y, r; Coin(float x, float y, float r){this.x=x;this.y=y;this.r=r;} }
        class Particle {
            float x, y, vx, vy, life; int color;
            Particle(float x, float y, float vx, float vy, int color, float life) {
                this.x=x; this.y=y; this.vx=vx; this.vy=vy; this.color=color; this.life=life;
            }
        }
    }
}