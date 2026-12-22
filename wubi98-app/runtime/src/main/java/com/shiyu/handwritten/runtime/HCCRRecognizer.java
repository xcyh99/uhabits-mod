package com.shiyu.handwritten.runtime;

import android.content.res.AssetManager;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** 本地离线手写汉字识别运行时。 */
public final class HCCRRecognizer implements AutoCloseable {
    private static boolean nativeLibraryLoaded;
    public static synchronized void loadNativeLibrary(String name) {
        if (!nativeLibraryLoaded) {
            System.loadLibrary(name);
            nativeLibraryLoaded = true;
        }
    }

    private long nativeHandle;
    private final String[] idxToChar;

    public HCCRRecognizer(AssetManager assets, String paramName, String binName,
                          String charsetName) throws IOException {
        idxToChar = loadCharset(assets, charsetName);
        nativeHandle = nativeInit(assets, paramName, binName);
        if (nativeHandle == 0) throw new IOException("手写模型加载失败: " + paramName);
    }

    public synchronized Result[] predict(float[] input, int k) {
        if (nativeHandle == 0 || input == null || input.length != 4096 || k <= 0) return new Result[0];
        int[] indices = new int[k];
        float[] probabilities = new float[k];
        int n = nativePredict(nativeHandle, input, indices, probabilities, k);
        Result[] result = new Result[Math.max(0, Math.min(n, k))];
        for (int i = 0; i < result.length; i++) {
            int index = indices[i];
            String text = index >= 0 && index < idxToChar.length && idxToChar[index] != null
                    ? idxToChar[index] : "?";
            result[i] = new Result(text, probabilities[i]);
        }
        return result;
    }

    public synchronized boolean preprocess(byte[] gray, int width, int height, float[] output) {
        return nativeHandle != 0 && nativePreprocess(gray, width, height, output);
    }

    @Override public synchronized void close() {
        if (nativeHandle != 0) {
            nativeRelease(nativeHandle);
            nativeHandle = 0;
        }
    }

    private static String[] loadCharset(AssetManager assets, String name) throws IOException {
        try (InputStream stream = assets.open(name)) {
            byte[] bytes = new byte[stream.available()];
            int offset = 0;
            while (offset < bytes.length) {
                int count = stream.read(bytes, offset, bytes.length - offset);
                if (count < 0) break;
                offset += count;
            }
            JSONObject root = new JSONObject(new String(bytes, 0, offset, StandardCharsets.UTF_8));
            String[] chars = new String[root.getInt("num_classes")];
            JSONObject map = root.getJSONObject("char_to_idx");
            java.util.Iterator<String> it = map.keys();
            while (it.hasNext()) {
                String character = it.next();
                int index = map.getInt(character);
                if (index >= 0 && index < chars.length) chars[index] = character;
            }
            return chars;
        } catch (Exception e) {
            throw new IOException("手写字表加载失败: " + name, e);
        }
    }

    public static final class Result {
        public final String text;
        public final float probability;
        Result(String text, float probability) {
            this.text = text;
            this.probability = probability;
        }
    }

    private static native long nativeInit(AssetManager assets, String param, String bin);
    private static native int nativePredict(long handle, float[] input, int[] indices,
                                            float[] probabilities, int requested);
    private static native void nativeRelease(long handle);
    private static native boolean nativePreprocess(byte[] gray, int width, int height,
                                                   float[] output);
}
