/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.app.Activity;
import android.content.ContentValues;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaActionSound;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.MediaStore;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Pictures of oneself with the main camera: a mirrored view next to the lenses. */
public class RearCameraActivity extends Activity {

    private static final float[] ZOOMS = {0.6f, 1, 2, 5};
    private static final int[] DELAYS = {0, 3, 10};

    private final MediaActionSound mSound = new MediaActionSound();
    private TextureView mPreview;
    private TextView mCount;
    private TextView mDelayView;
    private TextView mZoomView;
    private View mFlash;
    private HandlerThread mThread;
    private Handler mCameraHandler;
    /** Guards everything below: the camera answers on its own thread. */
    private final Object mLock = new Object();
    private boolean mActive;
    private CameraDevice mCamera;
    private CameraCaptureSession mSession;
    private ImageReader mReader;
    private CaptureRequest.Builder mRequest;
    private Size mSize = new Size(1440, 1080);
    private Range<Float> mZoomRange = new Range<>(1f, 1f);
    private int mSensorOrientation = 90;
    private int mTilt;
    private int mDelay = 1;
    private int mZoom = 1;
    private int mLeft;
    private OrientationEventListener mOrientation;
    /** Nobody is there any more: the camera must not run in a pocket. */
    private static final long IDLE_MS = 120_000;
    private final Runnable mIdle = this::finish;

    private final Runnable mCountDown = new Runnable() {
        @Override
        public void run() {
            if (mLeft <= 0) {
                mCount.setVisibility(View.GONE);
                shoot();
                return;
            }
            mCount.setText(String.valueOf(mLeft--));
            mCount.setVisibility(View.VISIBLE);
            mCount.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setShowWhenLocked(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        mPreview = new TextureView(this);
        // Next to the lenses, so that nothing of the picture hides below them.
        final FrameLayout.LayoutParams free = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        free.leftMargin = Face.COVER;
        root.addView(mPreview, free);
        final LinearLayout tools = Ui.box(this, true, Gravity.CENTER_HORIZONTAL);
        mZoomView = Ui.chip(this, "1×", 0x99000000, 28, this::nextZoom);
        tools.addView(mZoomView, Ui.wrap(0, 0, 0, 26));
        tools.addView(Ui.button(this, R.drawable.ic_shutter, 0xCCFFFFFF, 120, R.string.shoot,
                this::press));
        mDelayView = Ui.chip(this, "", 0x99000000, 28, () -> {
            mDelay = (mDelay + 1) % DELAYS.length;
            showDelay();
        });
        tools.addView(mDelayView, Ui.wrap(0, 26, 0, 0));
        final FrameLayout.LayoutParams side = new FrameLayout.LayoutParams(150,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        side.rightMargin = 26;
        root.addView(tools, side);
        mCount = Ui.text(this, 220, Ui.WHITE, 700, 1);
        mCount.setShadowLayer(20, 0, 0, 0xCC000000);
        mCount.setVisibility(View.GONE);
        final FrameLayout.LayoutParams middle = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        middle.leftMargin = Face.COVER / 2;
        root.addView(mCount, middle);
        mFlash = new View(this);
        mFlash.setBackgroundColor(0xFFFFFFFF);
        mFlash.setAlpha(0);
        root.addView(mFlash);
        root.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                press();
            }
            return true;
        });
        setContentView(root);
        showDelay();
        mSound.load(MediaActionSound.SHUTTER_CLICK);
        mOrientation = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int degrees) {
                if (degrees != ORIENTATION_UNKNOWN) {
                    mTilt = (degrees + 45) / 90 % 4 * 90;
                }
            }
        };
    }

    @Override
    public void onUserInteraction() {
        mCount.removeCallbacks(mIdle);
        mCount.postDelayed(mIdle, IDLE_MS);
        controller().wake(IDLE_MS);
    }

    private RearController controller() {
        return ((RearApplication) getApplication()).getController();
    }

    private void showDelay() {
        mDelayView.setText(DELAYS[mDelay] == 0 ? getString(R.string.delay_off)
                : getString(R.string.delay_seconds, DELAYS[mDelay]));
    }

    private void press() {
        mCount.removeCallbacks(mCountDown);
        if (mCount.getVisibility() == View.VISIBLE) {
            mCount.setVisibility(View.GONE);
            return;
        }
        mLeft = DELAYS[mDelay];
        mCountDown.run();
    }

    @Override
    protected void onResume() {
        super.onResume();
        synchronized (mLock) {
            mActive = true;
        }
        mThread = new HandlerThread("rear-camera");
        mThread.start();
        mCameraHandler = new Handler(mThread.getLooper());
        mOrientation.enable();
        if (mPreview.isAvailable()) {
            open();
        } else {
            mPreview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
                    open();
                }

                @Override
                public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {
                    fit();
                }

                @Override
                public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
                    return true;
                }

                @Override
                public void onSurfaceTextureUpdated(SurfaceTexture texture) {
                }
            });
        }
        onUserInteraction();
        controller().appsChanged();
    }

    @Override
    protected void onPause() {
        mCount.removeCallbacks(mCountDown);
        mCount.removeCallbacks(mIdle);
        mOrientation.disable();
        synchronized (mLock) {
            mActive = false;
            mSession = null;
            mRequest = null;
            if (mCamera != null) {
                mCamera.close();
                mCamera = null;
            }
            if (mReader != null) {
                // A picture that is still on its way gets saved first.
                final ImageReader reader = mReader;
                mCameraHandler.postDelayed(reader::close, 1500);
                mReader = null;
            }
        }
        final HandlerThread thread = mThread;
        mCount.postDelayed(thread::quitSafely, 2000);
        super.onPause();
        controller().appsChanged();
        if (!isChangingConfigurations()) {
            finish();
        }
    }

    private void open() {
        final CameraManager cameras = getSystemService(CameraManager.class);
        try {
            for (String id : cameras.getCameraIdList()) {
                final CameraCharacteristics info = cameras.getCameraCharacteristics(id);
                if (info.get(CameraCharacteristics.LENS_FACING)
                        != CameraCharacteristics.LENS_FACING_BACK) {
                    continue;
                }
                mSensorOrientation = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
                final Range<Float> zoom = info.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
                mZoomRange = zoom == null ? mZoomRange : zoom;
                final StreamConfigurationMap map =
                        info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                Size picture = new Size(0, 0);
                for (Size size : map.getOutputSizes(ImageFormat.JPEG)) {
                    if (size.getWidth() * 3 == size.getHeight() * 4
                            && size.getWidth() > picture.getWidth()) {
                        picture = size;
                    }
                }
                mReader = ImageReader.newInstance(picture.getWidth(), picture.getHeight(),
                        ImageFormat.JPEG, 2);
                mReader.setOnImageAvailableListener(this::save, mCameraHandler);
                cameras.openCamera(id, new CameraDevice.StateCallback() {
                    @Override
                    public void onOpened(CameraDevice camera) {
                        synchronized (mLock) {
                            if (!mActive) {
                                camera.close();
                                return;
                            }
                            mCamera = camera;
                            preview();
                        }
                    }

                    @Override
                    public void onDisconnected(CameraDevice camera) {
                        camera.close();
                        runOnUiThread(RearCameraActivity.this::finish);
                    }

                    @Override
                    public void onError(CameraDevice camera, int error) {
                        Log.w(RearController.TAG, "Camera error " + error);
                        onDisconnected(camera);
                    }
                }, mCameraHandler);
                return;
            }
            Log.w(RearController.TAG, "No back camera");
            finish();
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(RearController.TAG, "Cannot open the camera", e);
            finish();
        }
    }

    private void preview() {
        final SurfaceTexture texture = mPreview.getSurfaceTexture();
        if (texture == null || mCamera == null || mReader == null) {
            return;
        }
        texture.setDefaultBufferSize(mSize.getWidth(), mSize.getHeight());
        runOnUiThread(this::fit);
        final Surface surface = new Surface(texture);
        try {
            mRequest = mCamera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            mRequest.addTarget(surface);
            common(mRequest);
            mCamera.createCaptureSession(new SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    List.of(new OutputConfiguration(surface),
                            new OutputConfiguration(mReader.getSurface())),
                    mCameraHandler::post, new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession session) {
                            synchronized (mLock) {
                                if (mActive) {
                                    mSession = session;
                                    repeat();
                                }
                            }
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession session) {
                            Log.w(RearController.TAG, "The camera refused the view");
                            runOnUiThread(RearCameraActivity.this::finish);
                        }
                    }));
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(RearController.TAG, "Cannot start the view", e);
        }
    }

    private void common(CaptureRequest.Builder request) {
        request.set(CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        request.set(CaptureRequest.STATISTICS_FACE_DETECT_MODE,
                CaptureRequest.STATISTICS_FACE_DETECT_MODE_SIMPLE);
        request.set(CaptureRequest.CONTROL_ZOOM_RATIO, mZoomRange.clamp(ZOOMS[mZoom]));
    }

    private void repeat() {
        try {
            if (mSession != null && mRequest != null) {
                mSession.setRepeatingRequest(mRequest.build(), null, mCameraHandler);
            }
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(RearController.TAG, "The view stopped", e);
        }
    }

    private void nextZoom() {
        do {
            mZoom = (mZoom + 1) % ZOOMS.length;
        } while (!mZoomRange.contains(ZOOMS[mZoom]) && ZOOMS[mZoom] != 1);
        mZoomView.setText(ZOOMS[mZoom] == (int) ZOOMS[mZoom] ? (int) ZOOMS[mZoom] + "×"
                : ZOOMS[mZoom] + "×");
        if (mRequest != null) {
            common(mRequest);
            repeat();
        }
    }

    /**
     * The camera service already turns the picture upright for the phone in portrait, whatever
     * display it is for, and the panel is read with the phone in portrait. What is left to do is
     * the shape, the mirror that people expect of a view of themselves, and the panel's own turn
     * when it is used upside down.
     */
    private void fit() {
        final float w = mPreview.getWidth();
        final float h = mPreview.getHeight();
        if (w == 0 || h == 0) {
            return;
        }
        final boolean turned = mSensorOrientation % 180 == 90;
        final float bw = turned ? mSize.getHeight() : mSize.getWidth();
        final float bh = turned ? mSize.getWidth() : mSize.getHeight();
        final float scale = Math.max(w / bw, h / bh);
        final Matrix matrix = new Matrix();
        matrix.setScale(-scale * bw / w, scale * bh / h, w / 2, h / 2);
        if (getDisplay() != null && getDisplay().getRotation() == Surface.ROTATION_270) {
            matrix.postRotate(180, w / 2, h / 2);
        }
        mPreview.setTransform(matrix);
    }

    private void shoot() {
        if (mCamera == null || mSession == null) {
            return;
        }
        try {
            final CaptureRequest.Builder shot =
                    mCamera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            shot.addTarget(mReader.getSurface());
            common(shot);
            shot.set(CaptureRequest.JPEG_ORIENTATION, (mSensorOrientation + mTilt) % 360);
            shot.set(CaptureRequest.JPEG_QUALITY, (byte) 95);
            mSession.capture(shot.build(), null, mCameraHandler);
            mSound.play(MediaActionSound.SHUTTER_CLICK);
            mFlash.setAlpha(0.9f);
            mFlash.animate().alpha(0).setDuration(320).start();
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(RearController.TAG, "No picture", e);
        }
    }

    private void save(ImageReader reader) {
        try (Image image = reader.acquireNextImage()) {
            if (image == null) {
                return;
            }
            final ByteBuffer buffer = image.getPlanes()[0].getBuffer();
            final byte[] data = new byte[buffer.remaining()];
            buffer.get(data);
            final ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, "IMG_"
                    + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date())
                    + "_REAR.jpg");
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Camera");
            final Uri uri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                out.write(data);
            }
        } catch (java.io.IOException | RuntimeException e) {
            Log.w(RearController.TAG, "Cannot keep the picture", e);
        }
    }

    @Override
    protected void onDestroy() {
        mSound.release();
        super.onDestroy();
    }
}
