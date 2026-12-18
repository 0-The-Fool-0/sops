import com.cyberbotics.webots.controller.*;
import org.vosk.*;
import javax.sound.sampled.*;
import java.nio.file.*;
import java.util.List;

public class HouseFinder {
    enum State { WAIT, SEARCH, APPROACH, AVOID, FOUND }
    static State state = State.WAIT;
    static final List<String> colors = List.of("красный", "зелёный", "синий");
    static final List<String> numbers = List.of("один", "два", "три");
    static final int[] rgb = {0xCC2020, 0x20CC20, 0x2020CC};
    static int color = -1, number;
    static Motor left, right;

    static void command(boolean file) throws Exception {
        if (file) {
            parse(Files.readString(Path.of("command.txt")));
            if (color < 0 || number == 0) throw new IllegalArgumentException("Нужны цвет и номер");
            return;
        }
        LibVosk.setLogLevel(LogLevel.WARNINGS);
        var format = new AudioFormat(16000, 16, 1, true, false);
        try (var model = new Model("vosk-model-small-ru-0.22");
             var recognizer = new Recognizer(model, 16000,
                 "[\"красный\",\"зелёный\",\"синий\",\"один\",\"два\",\"три\",\"[unk]\"]");
             var mic = AudioSystem.getTargetDataLine(format)) {
            mic.open(format);
            mic.start();
            System.out.println("Назовите цвет и номер, например «красный два»");
            byte[] data = new byte[4000];
            while (color < 0 || number == 0)
                if (recognizer.acceptWaveForm(data, mic.read(data, 0, data.length)))
                    parse(recognizer.getResult());
        }
    }

    static void parse(String text) {
        for (String word : text.toLowerCase().replace("зеленый", "зелёный").split("[^а-яё]+")) {
            if (colors.contains(word)) color = colors.indexOf(word);
            if (numbers.contains(word)) number = numbers.indexOf(word) + 1;
        }
    }

    static boolean matches(int pixel, int ref, int tolerance) {
        for (int shift = 0; shift <= 16; shift += 8)
            if (Math.abs((pixel >> shift & 255) - (ref >> shift & 255)) > tolerance) return false;
        return true;
    }

    // От уровня камеры до пола считаем отдельные чёрные полосы.
    static int depth(int[] image, int w, int h, int x) {
        int stripes = 0;
        boolean black = false;
        for (int y = h / 2; y < h; y++) {
            int p = image[y * w + x];
            if (matches(p, rgb[color], 75)) black = false;
            else if (matches(p, 0, 70)) {
                if (!black) stripes++;
                black = true;
            } else return !black && stripes == number ? y - h / 2 : 0;
        }
        return 0;
    }

    static void drive(double l, double r) {
        left.setVelocity(l);
        right.setVelocity(r);
    }

    static void change(State next, String event) {
        if (state != next) System.out.println(state + " -> " + event + " -> " + next);
        state = next;
    }

    public static void main(String[] args) throws Exception {
        Robot robot = new Robot();
        left = robot.getMotor("left wheel motor");
        right = robot.getMotor("right wheel motor");
        left.setPosition(Double.POSITIVE_INFINITY);
        right.setPosition(Double.POSITIVE_INFINITY);
        drive(0, 0);
        Camera camera = robot.getCamera("camera");
        camera.enable(32);
        int w = camera.getWidth(), h = camera.getHeight();
        DistanceSensor[] ps = new DistanceSensor[8];
        for (int i = 0; i < 8; i++) {
            ps[i] = robot.getDistanceSensor("ps" + i);
            ps[i].enable(32);
        }
        int scan = 0, turn = 0;
        while (robot.step(32) != -1) {
            switch (state) {
                case WAIT -> {
                    command(args.length > 0 && args[0].equals("file"));
                    change(State.SEARCH, colors.get(color) + " " + number);
                }
                case SEARCH, APPROACH -> {
                    int[] image = camera.getImage();
                    int start = 0, width = 0, center = 0;
                    for (int x = 0; x < w; x++) {
                        if (depth(image, w, h, x) < 9) start = x + 1;
                        else if (x - start + 1 > width) {
                            width = x - start + 1;
                            center = start + width / 2;
                        }
                    }
                    if (width >= 12 && depth(image, w, h, center) >= 70 && Math.abs(center - w/2) < 30) {
                        drive(0, 0);
                        change(State.FOUND, "цель рядом");
                    } else if (ps[0].getValue() > 145 || ps[7].getValue() > 145 ||
                               ps[1].getValue() > 200 || ps[6].getValue() > 200) {
                        turn = 24;
                        drive(-3, 3);
                        change(State.AVOID, "препятствие");
                    } else if (width >= 12) {
                        double delta = (center - w/2) * 0.025;
                        drive(3 + delta, 3 - delta);
                        change(State.APPROACH, "совпали цвет и номер");
                    } else {
                        change(State.SEARCH, "цель потеряна");
                        if (scan++ % 190 < 112) drive(-2.5, 2.5);
                        else drive(4, 4);
                    }
                }
                case AVOID -> {
                    if (--turn == 0) {
                        drive(4, 4);
                        scan = 112;
                        change(State.SEARCH, "поворот завершён");
                    }
                }
                case FOUND -> drive(0, 0);
            }
        }
    }
}
