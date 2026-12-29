/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import java.io.IOException;
import java.util.Date;

/** Shows a face, on the rear screen or as a preview, and draws no more often than it needs to. */
class FaceView extends FrameLayout implements RearState.Listener {

    private final boolean mPreview;
    private final Drawing mDrawing;
    private final Paint mLens = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Face mFace;
    private long mStart;
    private boolean mDozing;
    private boolean mRunning = true;
    private TextureView mVideo;
    private MediaPlayer mPlayer;

    FaceView(Context context, boolean preview) {
        super(context);
        mPreview = preview;
        mDrawing = new Drawing(context);
        addView(mDrawing, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    void setFace(FaceConfig cfg) {
        release();
        mFace = Face.create(getContext(), cfg);
        mStart = SystemClock.uptimeMillis();
        if (cfg.video && cfg.media.length > 0 && FaceConfig.PHOTO.equals(cfg.type)) {
            startVideo(cfg.media[0]);
        }
        mDrawing.invalidate();
    }

    Face face() {
        return mFace;
    }

    void setDozing(boolean dozing) {
        if (mDozing != dozing) {
            mDozing = dozing;
            updateVideo();
            mDrawing.invalidate();
        }
    }

    /** Off while nobody can see it. */
    void setRunning(boolean running) {
        if (mRunning != running) {
            mRunning = running;
            updateVideo();
            mDrawing.invalidate();
        }
    }

    void release() {
        if (mPlayer != null) {
            mPlayer.release();
            mPlayer = null;
        }
        if (mVideo != null) {
            removeView(mVideo);
            mVideo = null;
        }
        if (mFace != null) {
            mFace.release();
        }
    }

    private void updateVideo() {
        if (mVideo != null) {
            mVideo.setVisibility(mDozing ? INVISIBLE : VISIBLE);
        }
        if (mPlayer != null) {
            if (mRunning && !mDozing) {
                mPlayer.start();
            } else {
                mPlayer.pause();
            }
        }
    }

    private void startVideo(String name) {
        mVideo = new TextureView(getContext());
        addView(mVideo, 0,
                new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        mVideo.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
                final MediaPlayer player = new MediaPlayer();
                try {
                    player.setDataSource(
                            Faces.Photo.file(getContext(), name).getPath());
                    player.setSurface(new Surface(texture));
                    player.setLooping(true);
                    player.setVolume(0, 0);
                    player.setOnVideoSizeChangedListener((p, vw, vh) -> crop(vw, vh));
                    player.setOnPreparedListener(p -> {
                        mPlayer = p;
                        updateVideo();
                    });
                    player.prepareAsync();
                } catch (IOException | RuntimeException e) {
                    Log.w("PandoraRearDisplay", "Cannot play the video", e);
                    player.release();
                }
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
                if (mPlayer != null) {
                    mPlayer.release();
                    mPlayer = null;
                }
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture texture) {
            }
        });
    }

    private void crop(int w, int h) {
        if (mVideo == null || w == 0 || h == 0) {
            return;
        }
        final float vw = mVideo.getWidth();
        final float vh = mVideo.getHeight();
        final float scale = Math.max(vw / w, vh / h);
        final Matrix matrix = new Matrix();
        matrix.setScale(w * scale / vw, h * scale / vh, vw / 2, vh / 2);
        mVideo.setTransform(matrix);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        RearState.get(getContext()).listeners.add(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        RearState.get(getContext()).listeners.remove(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void onStateChanged() {
        mDrawing.invalidate();
    }

    private final class Drawing extends View {
        Drawing(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (mFace == null) {
                return;
            }
            canvas.save();
            canvas.scale(getWidth() / (float) Face.W, getHeight() / (float) Face.H);
            canvas.clipRect(0, 0, Face.W, Face.H);
            final Date now = new Date();
            if (mDozing) {
                mFace.drawDozing(canvas, now);
            } else {
                mFace.draw(canvas, now, (SystemClock.uptimeMillis() - mStart) / 1000f);
            }
            if (mPreview) {
                mLens.setColor(Color.BLACK);
                canvas.drawCircle(150, 146, 112, mLens);
                canvas.drawCircle(150, 426, 112, mLens);
                mLens.setColor(0xFF20242B);
                canvas.drawCircle(150, 146, 58, mLens);
                canvas.drawCircle(150, 426, 58, mLens);
            }
            canvas.restore();
            final int fps = mFace.fps();
            if (mRunning && !mDozing && fps > 0) {
                if (fps == 1) {
                    postInvalidateDelayed(1000 - System.currentTimeMillis() % 1000);
                } else {
                    postInvalidateDelayed(1000 / fps - 8);
                }
            }
        }
    }
}
