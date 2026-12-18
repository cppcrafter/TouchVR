package ru.cardboard.hands;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.util.Range;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;

import com.google.mediapipe.framework.image.ByteBufferImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.Landmark;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Single-use camera/analysis session. Consumers run off the UI and GL threads. */
final class HandTracker implements AutoCloseable {
    private static final String MODEL_ASSET = "hand_landmarker.task";
    private static final Size LOW = new Size(320, 240);
    private static final Size MEDIUM = new Size(480, 360);
    private static final int[] PAIRS = {0, 5, 0, 9, 0, 13, 0, 17, 5, 17, 5, 13, 9, 17};
    private final float[] depthSamples = new float[PAIRS.length / 2];
    private final Context context;
    private volatile String language = "ru";
    void setLanguage(String code) { if (TouchLanguage.valid(code)) language = code; }
    private String tr(String ru,String en,String pt,String id) { return TouchLanguage.text(language,ru,en,pt,id); }
    private final boolean medium;
    private final Consumer<float[]> landmarks;
    private final Consumer<String> status;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean busy = new AtomicBoolean();
    private final ExecutorService inference = Executors.newSingleThreadExecutor(r ->
        new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "Hands-inference"));
    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private boolean opening;
    private boolean cleaned;
    private HandLandmarker model;
    private volatile boolean externalSource, externalReady;
    private volatile CountDownLatch externalImageReleased;
    private int cropLeft, cropTop, cropWidth, cropHeight;
    private int[] sampleX, sampleY;
    private float centerX = .5f, centerY = .5f;
    private ByteBuffer rgbInput;
    private byte[] yBytes = new byte[0], uBytes = new byte[0], vBytes = new byte[0];
    private byte[] pixels;
    private int rotation, imageWidth, imageHeight;
    private float fx, fy;
    private volatile long lastAcceptedNs;
    private long lastTimestampMs = -1;
    private long lastDepthMs = -1;
    private float stableDepth;

    // RGB coefficients indexed by the unsigned camera bytes. Keeps the inner loop exact.
    private static final int[] Y_SCALE = new int[256], U_GREEN = new int[256], U_BLUE = new int[256],
        V_GREEN = new int[256], V_RED = new int[256];
    static {
        for (int i = 0; i < 256; i++) {
            int c = i - 128;
            Y_SCALE[i] = 298 * Math.max(0, i - 16) + 128;
            U_GREEN[i] = -100 * c;
            U_BLUE[i] = 516 * c;
            V_GREEN[i] = -208 * c;
            V_RED[i] = 409 * c;
        }
    }
    interface MarkerListener { void position(float x,float y,float z); }
    private volatile MarkerListener markerListener;
    interface HeadFrameListener {
        void frame(Image image,int rotation,float fx,float fy,int width,int height,boolean realtime);
    }
    private HeadFrameListener headFrameListener;
    private boolean timestampRealtime;
    void setHeadFrameListener(HeadFrameListener listener){headFrameListener=listener;}
    private final AtomicBoolean markerBusy = new AtomicBoolean();
    private final ExecutorService markerWorker = Executors.newSingleThreadExecutor(r ->
        new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + 1);
            r.run();
        }, "Hands-pointer-marker"));
    private PointerMarker pointerMarker;
    private byte[] markerLuma;
    private long markerNextMs;
    private long lastMarkerHitMs = -1;
    void setMarkerListener(MarkerListener listener) { markerListener = listener; }
    private boolean handEnabled = true;
    /** Configure before starting this single-use session. */
    void setHandEnabled(boolean enabled) { handEnabled = enabled; }

    HandTracker(Context context, boolean medium, Consumer<float[]> landmarks, Consumer<String> status) {
        this.context = context.getApplicationContext();
        this.medium = medium;
        this.landmarks = landmarks;
        this.status = status;
    }

    synchronized void start(int displayRotation) {
        if (closed.get() || cameraThread != null || externalSource) return;
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            fail(tr("Нужно разрешение на камеру","Camera access is required","É necessário permitir o acesso à câmera","Akses kamera diperlukan"));
            return;
        }
        cameraThread = new HandlerThread("Hands-camera", Process.THREAD_PRIORITY_BACKGROUND);
        cameraThread.start();
        cameraHandler = new Handler(cameraThread.getLooper());
        inference.execute(() -> {
            try {
                if (closed.get()) return;
                if (handEnabled) createModel();
                if (!closed.get()) cameraHandler.post(() -> openCamera(displayRotation));
            } catch (RuntimeException | LinkageError error) {
                fail(tr("Не удалось запустить MediaPipe: ","Could not start MediaPipe: ","Não foi possível iniciar o MediaPipe: ","MediaPipe tidak dapat dimulai: ") + error.getClass().getSimpleName());
            }
        });
    }

    private void createModel() {
        // No delegate is selected: the Tasks SDK uses the CPU by default.
        BaseOptions base = BaseOptions.builder().setModelAssetPath(MODEL_ASSET).build();
        HandLandmarker.HandLandmarkerOptions options =
            HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base).setRunningMode(RunningMode.VIDEO).setNumHands(1)
                .setMinHandDetectionConfidence(0.5f).setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f).build();
        model = HandLandmarker.createFromOptions(context, options);
    }

    /** Uses the AR session's CPU images; does not open a second camera. */
    synchronized void startExternal(int displayRotation, int rearSensorOrientation) {
        if (closed.get() || cameraThread != null || externalSource) return;
        externalSource = true;
        int normalized = ((rearSensorOrientation - displayDegrees(displayRotation)) % 360 + 360) % 360;
        rotation = normalized % 90 == 0 ? normalized : 0;
        Size target = medium ? MEDIUM : LOW;
        imageWidth = rotation % 180 == 0 ? target.getWidth() : target.getHeight();
        imageHeight = rotation % 180 == 0 ? target.getHeight() : target.getWidth();
        inference.execute(() -> {
            try {
                if (closed.get()) return;
                if (handEnabled) createModel();
                externalReady = true;
            } catch (RuntimeException | LinkageError error) {
                fail(tr("Не удалось запустить MediaPipe: ","Could not start MediaPipe: ","Não foi possível iniciar o MediaPipe: ","MediaPipe tidak dapat dimulai: ") + error.getClass().getSimpleName());
            }
        });
    }

    boolean wantsExternalFrame() {
        return externalReady && !closed.get() && !busy.get()
            && System.nanoTime() - lastAcceptedNs >= frameInterval();
    }

    /** Consumes the image in all cases. No conversion or waiting on the caller/GL thread. */
    void offerExternal(Image image, float sourceFx, float sourceFy, float sourceCx, float sourceCy) {
        if (image == null) return;
        if (!wantsExternalFrame() || !busy.compareAndSet(false, true)) {
            image.close();
            return;
        }
        long now = System.nanoTime();
        lastAcceptedNs = now;
        CountDownLatch released=new CountDownLatch(1);
        externalImageReleased=released;
        try {
            inference.execute(() -> analyze(image, now / 1_000_000L,
                sourceFx, sourceFy, sourceCx, sourceCy,released));
        } catch (RejectedExecutionException error) {
            try {image.close();} finally {released.countDown();busy.set(false);}
        }
    }

    /** Call after stopping the GL producer; wait for YUV copy/close, never model inference. */
    void awaitExternalImageRelease() {
        CountDownLatch release=externalImageReleased;
        if(release!=null)try{release.await(90, TimeUnit.MILLISECONDS);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
    }

    private long frameInterval() { return medium ? 49_000_000L : 65_000_000L; }

    @SuppressLint("MissingPermission")
    private void openCamera(int displayRotation) {
        if (closed.get()) return;
        CameraManager manager = context.getSystemService(CameraManager.class);
        if (manager == null) { fail(tr("Камера недоступна","Camera unavailable","Câmera indisponível","Kamera tidak tersedia")); return; }
        try {
            String selectedId = null;
            CameraCharacteristics selected = null;
            Size requested = medium ? MEDIUM : LOW;
            Size fallback = medium ? LOW : MEDIUM;
            Size size = null;
            // Search the requested size on all rear cameras before accepting the fallback.
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != CameraCharacteristics.LENS_FACING_BACK) continue;
                StreamConfigurationMap cfg = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                Size[] supported = cfg == null ? null : cfg.getOutputSizes(ImageFormat.YUV_420_888);
                if (supported == null) continue;
                if (Arrays.asList(supported).contains(requested)) {
                    selectedId = id; selected = c; size = requested;
                    break;
                }
                if (selectedId == null && Arrays.asList(supported).contains(fallback)) {
                    selectedId = id; selected = c; size = fallback;
                }
            }
            if (selectedId == null || selected == null || size == null) {
                fail(tr("Задняя камера не поддерживает YUV 320×240 или 480×360","Rear camera does not support YUV 320×240 or 480×360","A câmera traseira não oferece YUV em 320×240 ou 480×360","Kamera belakang tidak mendukung YUV 320×240 atau 480×360"));
                return;
            }
            Integer orientation = selected.get(CameraCharacteristics.SENSOR_ORIENTATION);
            // Clockwise buffer rotation relative to the display. The rear camera faces
            // opposite the screen, so subtract the display rotation as CameraX does.
            rotation = ((orientation == null ? 0 : orientation) - displayDegrees(displayRotation) + 360) % 360;
            imageWidth = rotation % 180 == 0 ? size.getWidth() : size.getHeight();
            imageHeight = rotation % 180 == 0 ? size.getHeight() : size.getWidth();
            calibrate(selected, size);
            Integer timestampSource=selected.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE);
            timestampRealtime=timestampSource!=null&&timestampSource==CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME;
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 3);
            reader.setOnImageAvailableListener(this::onImage, cameraHandler);
            final Size picked = size;
            final boolean hasAf = supportsAutoFocus(selected);
            final Range<Integer> fps = pickFps(selected);
            opening = true;
            try {
                manager.openCamera(selectedId, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice device) {
                        opening = false;
                        if (closed.get()) {
                            device.close(); shutdownCamera(); return;
                        }
                        camera = device;
                        configure(device, picked, hasAf, fps, !picked.equals(requested));
                    }
                    @Override public void onDisconnected(CameraDevice device) {
                        opening = false;
                        device.close();
                        if (closed.get()) shutdownCamera();
                        else fail(tr("Камера отключена","Camera disconnected","Câmera desconectada","Kamera terputus"));
                    }
                    @Override public void onError(CameraDevice device, int error) {
                        opening = false;
                        device.close();
                        if (closed.get()) shutdownCamera();
                        else fail(tr("Ошибка камеры: ","Camera error: ","Erro da câmera: ","Kesalahan kamera: ") + error);
                    }
                }, cameraHandler);
            } catch (CameraAccessException | RuntimeException error) {
                opening = false;
                throw error;
            }
        } catch (CameraAccessException | RuntimeException error) {
            fail(tr("Не удалось открыть камеру: ","Could not open the camera: ","Não foi possível abrir a câmera: ","Kamera tidak dapat dibuka: ") + error.getClass().getSimpleName());
        }
    }

    private void configure(CameraDevice device, Size size, boolean hasAf,
                           Range<Integer> fps, boolean fallback) {
        try {
            Surface input = reader.getSurface();
            CaptureRequest.Builder request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(input);
            if (hasAf) request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
            if (fps != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps);
            device.createCaptureSession(Collections.singletonList(input), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession opened) {
                    if (closed.get()) { opened.close(); return; }
                    session = opened;
                    try {
                        opened.setRepeatingRequest(request.build(), null, cameraHandler);
                        if (!closed.get()) status.accept(tr("Камера ","Camera ","Câmera ","Kamera ") + size.getWidth() + "×" + size.getHeight()
                            + (fallback ? tr(" · запасной режим"," · fallback"," · modo alternativo"," · mode cadangan") : ""));
                    } catch (CameraAccessException | RuntimeException e) {
                        fail(tr("Не удалось начать захват камеры","Could not start camera capture","Não foi possível iniciar a captura da câmera","Pengambilan gambar kamera tidak dapat dimulai"));
                    }
                }
                @Override public void onConfigureFailed(CameraCaptureSession failed) {
                    failed.close();
                    fail(tr("Не удалось настроить поток камеры","Could not configure the camera stream","Não foi possível configurar o fluxo da câmera","Aliran kamera tidak dapat dikonfigurasi"));
                }
            }, cameraHandler);
        } catch (CameraAccessException | RuntimeException e) {
            fail(tr("Не удалось создать поток камеры","Could not create the camera stream","Não foi possível criar o fluxo da câmera","Aliran kamera tidak dapat dibuat"));
        }
    }

    private static boolean supportsAutoFocus(CameraCharacteristics c) {
        int[] modes = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        if (modes != null) for (int mode : modes)
            if (mode == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO) return true;
        return false;
    }

    private Range<Integer> pickFps(CameraCharacteristics c) {
        Range<Integer>[] supported = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        if (supported == null) return null;
        int target = medium ? 20 : 15;
        Range<Integer> best = null;
        int score = Integer.MAX_VALUE;
        for (Range<Integer> candidate : supported) {
            if (candidate.getUpper() < 10) continue;
            int cost = Math.abs(candidate.getUpper() - target) * 4
                + Math.abs(candidate.getLower() - target);
            if (candidate.getUpper() < target) cost += 10;
            if (cost < score) { best = candidate; score = cost; }
        }
        return best;
    }

    private static int displayDegrees(int displayRotation) {
        switch (displayRotation) {
            case Surface.ROTATION_90: return 90;
            case Surface.ROTATION_180: return 180;
            case Surface.ROTATION_270: return 270;
            default: return 0;
        }
    }

    private void calibrate(CameraCharacteristics c, Size size) {
        int w = size.getWidth(), h = size.getHeight();
        float kx = w * 0.88f, ky = kx;
        float[] calibration = c.get(CameraCharacteristics.LENS_INTRINSIC_CALIBRATION);
        Rect domain = c.get(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE);
        if (domain == null) domain = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        if (calibration != null && calibration.length >= 4 && calibration[0] > 0 && calibration[1] > 0
                && domain != null && domain.width() > 0 && domain.height() > 0) {
            float scale = Math.max(w / (float) domain.width(), h / (float) domain.height());
            kx = calibration[0] * scale;
            ky = calibration[1] * scale;
        } else {
            float[] focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            SizeF sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            if (focal != null && focal.length > 0 && focal[0] > 0f && sensor != null
                    && sensor.getWidth() > 0f && sensor.getHeight() > 0f) {
                kx = focal[0] * Math.max(w / sensor.getWidth(), h / sensor.getHeight());
                ky = kx;
            }
        }
        switch (rotation) {
            case 90: case 270: fx = ky; fy = kx; break;
            default: fx = kx; fy = ky; break;
        }
    }

    private void onImage(ImageReader source) {
        Image image;
        try { image = source.acquireLatestImage(); }
        catch (IllegalStateException ignored) { return; }
        if (image == null) return;
        if(!closed.get()&&headFrameListener!=null)
            headFrameListener.frame(image,rotation,fx,fy,imageWidth,imageHeight,timestampRealtime);
        long now = System.nanoTime();
        // Leave room for Camera2 callback jitter around the nominal 15/20 fps period.
        // Otherwise a healthy camera can lose every second frame despite idle inference.
        // External AR frames retain their original rate cap.
        long interval = medium ? 38_000_000L : 51_000_000L;
        if (closed.get() || now - lastAcceptedNs < interval || !busy.compareAndSet(false, true)) {
            image.close();
            return;
        }
        lastAcceptedNs = now;
        try {
            inference.execute(() -> analyze(image, now / 1_000_000L, 0f, 0f, 0f, 0f,null));
        } catch (RejectedExecutionException error) {
            image.close();
            busy.set(false);
        }
    }

    private void analyze(Image image, long captureMs, float sourceFx, float sourceFy,
                         float sourceCx, float sourceCy, CountDownLatch released) {
        MarkerListener listener = markerListener;
        boolean captureMarker = listener != null && captureMs >= markerNextMs &&
            markerBusy.compareAndSet(false, true);
        boolean submitted = false;
        try {
            try (Image frame = image) {
                if (closed.get() || (!handEnabled && !captureMarker)) return;
                toRgb(frame, sourceFx, sourceFy, sourceCx, sourceCy, captureMarker);
                if (captureMarker) markerNextMs = captureMs + (handEnabled ? 85 : (medium ? 38 : 51));
            } finally {if(released!=null)released.countDown();}
            if (closed.get()) return;
            lastTimestampMs = Math.max(lastTimestampMs + 1, captureMs);
            if (handEnabled) {
                MPImage mp = new ByteBufferImageBuilder(rgbInput,imageWidth,imageHeight,MPImage.IMAGE_FORMAT_RGB).build();
                try {
                    HandLandmarkerResult result = model.detectForVideo(mp,lastTimestampMs);
                    if (!closed.get()) landmarks.accept(project(result));
                } finally { mp.close(); }
            }
            if (captureMarker && !closed.get()) {
                byte[] frame = markerLuma;
                int w = imageWidth, h = imageHeight;
                float kx = fx, ky = fy, cx = centerX * w, cy = centerY * h;
                try {
                    markerWorker.execute(() -> {
                        try {
                            if (closed.get() || markerListener != listener) return;
                            if (pointerMarker == null) pointerMarker = new PointerMarker();
                            PointerMarker.Sample point = pointerMarker.detect(frame,w,h,kx,ky,cx,cy);
                            if (closed.get() || markerListener != listener) return;
                            if (point != null) {
                                lastMarkerHitMs = captureMs;
                                listener.position(point.x,point.y,point.z);
                            } else if (lastMarkerHitMs >= 0 && captureMs - lastMarkerHitMs > 155) {
                                lastMarkerHitMs = -1;
                                listener.position(Float.NaN,Float.NaN,Float.NaN);
                            }
                        } catch (RuntimeException ignored) {
                            if (!closed.get() && markerListener == listener) {
                                try { listener.position(Float.NaN,Float.NaN,Float.NaN); }
                                catch (RuntimeException suppressed) { /* Keep hand tracking alive. */ }
                            }
                        } finally { markerBusy.set(false); }
                    });
                    submitted = true;
                } catch (RejectedExecutionException ignored) { /* Closing. */ }
            }
        } catch (RuntimeException | LinkageError e) {
            fail(tr("Не удалось обработать кадр: ","Could not process frame: ","Não foi possível processar o quadro: ","Bingkai tidak dapat diproses: ") + e.getClass().getSimpleName());
        } finally {
            if (captureMarker && !submitted) markerBusy.set(false);
            busy.set(false);
        }
    }

    private static byte[] copyPlane(Image.Plane plane, byte[] buffer) {
        ByteBuffer src = plane.getBuffer();
        int len = src.remaining();
        if (buffer.length < len) buffer = new byte[len];
        src.get(buffer, 0, len);
        return buffer;
    }

    private void toRgb(Image image,float sourceFx,float sourceFy,float sourceCx,float sourceCy,boolean captureMarker) {
        int w = image.getWidth(), h = image.getHeight();
        boolean sampleExternal = externalSource;
        if (sampleExternal) {
            Size target = medium ? MEDIUM : LOW;
            w = target.getWidth(); h = target.getHeight();
            prepareExternalSampling(image,w,h,sourceFx,sourceFy,sourceCx,sourceCy);
        }
        if (handEnabled && rgbInput == null) {
            // Camera widths/heights are multiples of four, as required by MediaPipe RGB rows.
            pixels = new byte[3 * imageWidth * imageHeight];
            rgbInput = ByteBuffer.allocateDirect(pixels.length);
        }
        if (captureMarker && markerLuma == null) markerLuma = new byte[imageWidth * imageHeight];
        Image.Plane[] planes = image.getPlanes();
        yBytes = copyPlane(planes[0], yBytes);
        if (!handEnabled) {
            int stride = planes[0].getRowStride(), pixel = planes[0].getPixelStride();
            int step = rotation == 90 ? h : rotation == 270 ? -h : rotation == 180 ? -1 : 1;
            for (int y=0;y<h;y++) {
                int row = (sampleExternal ? sampleY[y] : y) * stride;
                int dst = rotation == 90 ? h - 1 - y : rotation == 270 ? (w - 1) * h + y
                    : rotation == 180 ? (h - y) * w - 1 : y * w;
                for(int x=0;x<w;x++,dst+=step)
                    markerLuma[dst] = yBytes[row + (sampleExternal ? sampleX[x] : x) * pixel];
            }
            return;
        }
        uBytes = copyPlane(planes[1], uBytes);
        vBytes = copyPlane(planes[2], vBytes);
        int ys = planes[0].getRowStride(), us = planes[1].getRowStride(), vs = planes[2].getRowStride();
        int yp = planes[0].getPixelStride(), up = planes[1].getPixelStride(), vp = planes[2].getPixelStride();
        int step = rotation == 90 ? h : rotation == 270 ? -h : rotation == 180 ? -1 : 1;
        for (int y = 0; y < h; y++) {
            int sy = sampleExternal ? sampleY[y] : y;
            int yi = sy * ys, ui = (sy >> 1) * us, vi = (sy >> 1) * vs;
            int dst = rotation == 90 ? h - 1 - y : rotation == 270 ? (w - 1) * h + y
                : rotation == 180 ? (h - y) * w - 1 : y * w;
            int lastChromaX = -1, red = 0, green = 0, blue = 0;
            for (int x = 0; x < w; x++, dst += step) {
                int sx = sampleExternal ? sampleX[x] : x;
                byte luminance = yBytes[yi + sx * yp];
                if (captureMarker) markerLuma[dst] = luminance;
                int a = Y_SCALE[luminance & 255];
                int chromaX = sx >> 1;
                if (chromaX != lastChromaX) {
                    int u = uBytes[ui + chromaX * up] & 255;
                    int v = vBytes[vi + chromaX * vp] & 255;
                    red = V_RED[v];
                    green = U_GREEN[u] + V_GREEN[v];
                    blue = U_BLUE[u];
                    lastChromaX = chromaX;
                }
                int r = clampByte((a + red) >> 8);
                int g = clampByte((a + green) >> 8);
                int b = clampByte((a + blue) >> 8);
                int i = 3 * dst;
                pixels[i] = (byte) r;
                pixels[i + 1] = (byte) g;
                pixels[i + 2] = (byte) b;
            }
        }
        // Process synchronously before the next frame overwrites this buffer.
        rgbInput.clear();
        rgbInput.put(pixels);
        rgbInput.flip();
    }

    private void prepareExternalSampling(Image image, int width, int height,
                                         float sourceFx, float sourceFy, float sourceCx, float sourceCy) {
        Rect crop = image.getCropRect();
        int left = crop.left, top = crop.top;
        int nativeW = crop.width(), nativeH = crop.height();
        if ((long)nativeW * height > (long)nativeH * width) {
            int w = Math.max(1, nativeH * width / height);
            left += (nativeW - w) / 2;
            nativeW = w;
        } else {
            int h = Math.max(1, nativeW * height / width);
            top += (nativeH - h) / 2;
            nativeH = h;
        }
        if (sampleX == null) { sampleX = new int[width]; sampleY = new int[height]; }
        if (cropLeft != left || cropTop != top || cropWidth != nativeW || cropHeight != nativeH) {
            cropLeft = left; cropTop = top; cropWidth = nativeW; cropHeight = nativeH;
            for (int x = 0; x < width; x++)
                sampleX[x] = left + (int)(((2L * x + 1) * nativeW) / (2L * width));
            for (int y = 0; y < height; y++)
                sampleY[y] = top + (int)(((2L * y + 1) * nativeH) / (2L * height));
        }
        float kx = positive(sourceFx) ? sourceFx * width / nativeW : width * .88f;
        float ky = positive(sourceFy) ? sourceFy * height / nativeH : kx;
        float px = plausibleCenter((sourceCx - left) / nativeW);
        float py = plausibleCenter((sourceCy - top) / nativeH);
        switch (rotation) {
            case 90: fx = ky; fy = kx; centerX = 1f-py; centerY = px; break;
            case 180: fx = kx; fy = ky; centerX = 1f-px; centerY = 1f-py; break;
            case 270: fx = ky; fy = kx; centerX = py; centerY = 1f-px; break;
            default: fx = kx; fy = ky; centerX = px; centerY = py;
        }
    }

    private static boolean positive(float v) { return Float.isFinite(v) && v > 0; }
    private static float plausibleCenter(float v) {
        return Float.isFinite(v) && v > .35f && v < .65f ? v : .5f;
    }

    private float[] project(HandLandmarkerResult result) {
        if (result.landmarks().isEmpty()) return null;
        List<NormalizedLandmark> image = result.landmarks().get(0);
        if (image.size() != 21) return null;
        List<Landmark> world = result.worldLandmarks().isEmpty() ? Collections.emptyList()
            : result.worldLandmarks().get(0);
        // The metric world landmarks are centered on the hand, not the camera.
        // Approximate its global distance by estimating its apparent angular palm span.
        int n = 0;
        if (world.size() == 21) {
            for (int i = 0; i < PAIRS.length; i += 2) {
                int j = PAIRS[i], k = PAIRS[i + 1];
                NormalizedLandmark a = image.get(j), b = image.get(k);
                Landmark m = world.get(j), p = world.get(k);
                float angular = hypot((a.x() - b.x()) * imageWidth / fx,
                    (a.y() - b.y()) * imageHeight / fy);
                float metric = hypot(m.x() - p.x(), m.y() - p.y());
                if (angular > 0.015f && metric > 0.018f)
                    depthSamples[n++] = metric / angular;
            }
        }
        float depth;
        if (n > 0) {
            Arrays.sort(depthSamples, 0, n);
            depth = depthSamples[n / 2];
        } else {
            NormalizedLandmark a = image.get(0), b = image.get(9);
            depth = 0.078f / Math.max(0.025f, hypot((a.x() - b.x()) * imageWidth / fx,
                (a.y() - b.y()) * imageHeight / fy));
        }
        if (!Float.isFinite(depth)) return null;
        depth = Math.max(0.17f, Math.min(1.40f, depth));
        long dt = lastTimestampMs - lastDepthMs;
        if (lastDepthMs < 0 || dt > 220) stableDepth = depth;
        else {
            float change = Math.abs(depth - stableDepth);
            // Smooth small depth jitter; deliberate forward/back motion tracks quickly.
            float tau = change > .06f ? 25f : 100f;
            stableDepth += dt / (dt + tau) * (depth - stableDepth);
        }
        lastDepthMs = lastTimestampMs;
        depth = stableDepth;
        float ref = 0.5f * (image.get(0).z() + image.get(9).z());
        float metricRef = world.size() == 21 ? 0.5f * (world.get(0).z() + world.get(9).z()) : 0f;
        float[] coordinates = new float[63];
        for (int j = 0; j < 21; j++) {
            NormalizedLandmark lm = image.get(j);
            float delta = world.size() == 21 ? world.get(j).z() - metricRef
                : (lm.z() - ref) * imageWidth / fx * depth;
            float distance = Math.max(0.10f, depth + Math.max(-0.16f, Math.min(0.16f, delta)));
            int i = j * 3;
            // Center the displayed frame first, before wearer-specific alignment.
            coordinates[i] = (lm.x() - centerX) * imageWidth * distance / fx;
            coordinates[i + 1] = (centerY - lm.y()) * imageHeight * distance / fy;
            coordinates[i + 2] = -distance;
            if (!Float.isFinite(coordinates[i]) || !Float.isFinite(coordinates[i + 1])
                    || !Float.isFinite(coordinates[i + 2])) return null;
        }
        return coordinates;
    }

    private static int clampByte(int x) { return x < 0 ? 0 : Math.min(255, x); }
    private static float hypot(float x, float y) { return (float) Math.sqrt(x * x + y * y); }

    private void fail(String reason) {
        if (closed.get()) return;
        try { status.accept(reason); }
        finally { close(); }
    }

    @Override public synchronized void close() {
        if (!closed.compareAndSet(false, true)) return;
        markerListener = null;
        markerWorker.shutdown();
        if (cameraHandler != null) cameraHandler.post(this::shutdownCamera);
        else {
            if (externalSource) inference.execute(() -> releaseModelAndBuffers(null));
            inference.shutdown();
        }
    }

    private void shutdownCamera() {
        // Keep the callback Looper alive while CameraManager still owes us onOpened/onError.
        if (opening || cleaned) return;
        cleaned = true;
        if (session != null) { session.close(); session = null; }
        if (camera != null) { camera.close(); camera = null; }
        ImageReader old = reader;
        reader = null;
        if (old != null) old.setOnImageAvailableListener(null, null);
        // Queue behind conversion/inference: a reader must not invalidate a live Image.
        inference.execute(() -> releaseModelAndBuffers(old));
        inference.shutdown();
        cameraThread.quitSafely();
    }
    private void releaseModelAndBuffers(ImageReader old) {
        try {
            if (old != null) old.close();
        } finally {
            try {
                if (model != null) model.close();
            } finally {
                model = null;
                rgbInput = null;
                pixels = null;
                yBytes = uBytes = vBytes = null;
                sampleX = sampleY = null;
            }
        }
    }

}
