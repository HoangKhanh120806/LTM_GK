package client;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Ghi âm và phát lại tin nhắn thoại.
 * Định dạng âm thanh: PCM_SIGNED 16kHz, 16-bit, mono.
 */
public class AudioRecorder {

    /** Định dạng âm thanh dùng chung cho ghi và phát. */
    private static final AudioFormat FORMAT = new AudioFormat(16000, 16, 1, true, false);

    private TargetDataLine line;
    private ByteArrayOutputStream buffer;
    private volatile boolean recording = false;

    /**
     * Bắt đầu ghi âm. Chạy trên thread nền để không block EDT.
     *
     * @throws LineUnavailableException nếu không có microphone hoặc không thể mở line
     */
    public void startRecording() throws LineUnavailableException {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
        if (!AudioSystem.isLineSupported(info)) {
            throw new LineUnavailableException("TargetDataLine không được hỗ trợ trên hệ thống này");
        }
        line = (TargetDataLine) AudioSystem.getLine(info);
        line.open(FORMAT);
        line.start();
        recording = true;
        buffer = new ByteArrayOutputStream();

        // Đọc dữ liệu PCM thô trên thread nền
        Thread captureThread = new Thread(() -> {
            byte[] chunk = new byte[4096];
            while (recording) {
                int read = line.read(chunk, 0, chunk.length);
                if (read > 0) {
                    buffer.write(chunk, 0, read);
                }
            }
        }, "audio-capture");
        captureThread.setDaemon(true);
        captureThread.start();
    }

    /**
     * Dừng ghi âm và trả về dữ liệu WAV hoàn chỉnh (bao gồm WAV header).
     *
     * @return mảng byte chứa file WAV, hoặc mảng rỗng nếu có lỗi
     */
    public byte[] stopRecording() {
        recording = false;
        if (line != null) {
            line.stop();
            line.close();
        }
        if (buffer == null) return new byte[0];

        byte[] pcmData = buffer.toByteArray();
        // Bọc PCM thô thành WAV đúng chuẩn bằng AudioSystem.write
        try {
            ByteArrayInputStream pcmIn = new ByteArrayInputStream(pcmData);
            AudioInputStream audioInputStream = new AudioInputStream(pcmIn, FORMAT,
                    pcmData.length / FORMAT.getFrameSize());
            ByteArrayOutputStream wavOut = new ByteArrayOutputStream();
            AudioSystem.write(audioInputStream, AudioFileFormat.Type.WAVE, wavOut);
            return wavOut.toByteArray();
        } catch (IOException e) {
            System.err.println("AudioRecorder.stopRecording error: " + e.getMessage());
            return new byte[0];
        }
    }

    /**
     * Phát lại dữ liệu WAV trên thread nền (không block EDT).
     *
     * @param wavData mảng byte chứa file WAV
     */
    public static void play(byte[] wavData) {
        if (wavData == null || wavData.length == 0) return;
        Thread playThread = new Thread(() -> {
            try {
                ByteArrayInputStream bais = new ByteArrayInputStream(wavData);
                AudioInputStream ais = AudioSystem.getAudioInputStream(bais);
                AudioFormat fmt = ais.getFormat();
                DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
                if (!AudioSystem.isLineSupported(info)) {
                    System.err.println("AudioRecorder.play: SourceDataLine không được hỗ trợ");
                    return;
                }
                SourceDataLine sdl = (SourceDataLine) AudioSystem.getLine(info);
                sdl.open(fmt);
                sdl.start();
                byte[] buf = new byte[4096];
                int read;
                while ((read = ais.read(buf, 0, buf.length)) != -1) {
                    sdl.write(buf, 0, read);
                }
                sdl.drain();
                sdl.close();
                ais.close();
            } catch (Exception e) {
                System.err.println("AudioRecorder.play error: " + e.getMessage());
            }
        }, "audio-play");
        playThread.setDaemon(true);
        playThread.start();
    }
}
