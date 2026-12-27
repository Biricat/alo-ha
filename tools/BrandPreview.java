import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;

/** Run with a JDK 17 before building a fork. Output is self-contained and stays local. */
class BrandPreview {
    private final Path folder;
    private final List<String> errors = new ArrayList<>();
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final Pattern COLOR = Pattern.compile("#[a-fA-F0-9]{6}");

    BrandPreview(Path folder) { this.folder = folder; }

    interface Check { String check(Path file) throws Exception; }

    String read(String filename, String expected, Check check) {
        var file = folder.resolve(filename);
        try {
            if (!Files.isRegularFile(file)) throw new IOException("file missing");
            if (Files.size(file) > 16 * 1024 * 1024) throw new IOException("preview limit is 16 MB");
            return check.check(file);
        } catch (Exception e) {
            errors.add(file + " — expected " + expected + " (" + e.getMessage() + ")");
            return "";
        }
    }

    static String image(String type, byte[] bytes) {
        return "data:image/" + type + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    static String launcher(Path file) throws Exception {
        try (var input = ImageIO.createImageInputStream(file.toFile())) {
            var reader = ImageIO.getImageReadersByFormatName("png").next();
            try {
                reader.setInput(input);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if (w != h || w < 1024 || w > 8192) throw new IOException(w + " × " + h);
                var icon = reader.read(0);
                if (icon.getColorModel().hasAlpha()) {
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                        if ((icon.getRGB(x,y) >>> 24) != 255) throw new IOException("transparent pixel");
                }
            } finally { reader.dispose(); }
        }
        return image("png", Files.readAllBytes(file));
    }

    static Element root(Path file) throws Exception {
        var parser = DocumentBuilderFactory.newInstance();
        parser.setNamespaceAware(true);
        parser.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        parser.setFeature("http://xml.org/sax/features/external-general-entities", false);
        parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        return parser.newDocumentBuilder().parse(file.toFile()).getDocumentElement();
    }

    boolean multiColor;

    String mark(Path file) throws Exception {
        var svg = root(file);
        var box = svg.getAttribute("viewBox").trim().split("[,\\s]+");
        if (!"svg".equals(svg.getLocalName()) || box.length != 4 ||
            Double.parseDouble(box[0]) != 0 || Double.parseDouble(box[1]) != 0 ||
            !Double.isFinite(Double.parseDouble(box[2])) || Double.parseDouble(box[2]) <= 0 || Double.parseDouble(box[2]) != Double.parseDouble(box[3]))
            throw new IOException("invalid viewBox");
        var shapes = svg.getElementsByTagName("*");
        boolean draw = false;
        for (int i = 0; i < shapes.getLength(); i++) {
            var shape = (Element)shapes.item(i);
            switch (shape.getLocalName()) {
                case "path" -> draw |= shape.getAttribute("d").trim().matches("(?s)[Mm].+");
                case "circle" -> draw |= Double.parseDouble(shape.getAttribute("r")) > 0;
                case "g", "title", "desc" -> {}
                default -> throw new IOException("unsupported " + shape.getLocalName());
            }
        }
        if (!draw) throw new IOException("empty mark");
        multiColor = Pattern.compile("(?:fill|stroke)=\"#([0-9A-Fa-f]{6})\"")
            .matcher(Files.readString(file)).results().map(m -> m.group(1).toUpperCase(Locale.ROOT)).distinct().count() > 1;
        return image("svg+xml", Files.readAllBytes(file));
    }

    static String attr(Element e, String key) { return e.getAttributeNS(ANDROID, key); }

    static String notification(Path file) throws Exception {
        var vector = root(file);
        if (!"vector".equals(vector.getLocalName()) ||
            !attr(vector,"width").matches("24(\\.0+)?dp") || !attr(vector,"height").matches("24(\\.0+)?dp") ||
            Double.parseDouble(attr(vector,"viewportWidth")) != 24 || Double.parseDouble(attr(vector,"viewportHeight")) != 24)
            throw new IOException("incorrect dimensions");
        var svg = new StringBuilder("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>");
        var paths = vector.getElementsByTagName("path");
        if (paths.getLength() == 0) throw new IOException("missing path");
        String first = null;
        for (int i = 0; i < paths.getLength(); i++) {
            var path = (Element)paths.item(i);
            String ink = attr(path, "fillColor").toUpperCase(Locale.ROOT).replaceFirst("^#FF(?=.{6}$)", "#");
            if (!COLOR.matcher(ink).matches() || (first != null && !ink.equals(first)) ||
                !attr(path, "strokeColor").isEmpty() || !attr(path, "fillAlpha").matches("|1(\\.0+)?"))
                throw new IOException("use a single opaque fill");
            first = ink;
            String d = attr(path, "pathData").trim();
            if (!d.matches("[Mm][MmLlHhVvZzCcSsQqTtAaEe0-9.,+\\s-]+")) throw new IOException("invalid pathData");
            var rule = "evenOdd".equals(attr(path, "fillType")) ? "evenodd" : "nonzero";
            var transform = "";
            for (var parent = path.getParentNode(); parent instanceof Element group && group != vector; parent = group.getParentNode()) {
                if (!group.getLocalName().equals("group")) throw new IOException("unexpected group");
                double x = number(group,"pivotX",0), y = number(group,"pivotY",0);
                transform = "translate(" + (x + number(group,"translateX",0)) + " " + (y + number(group,"translateY",0)) +
                    ") rotate(" + number(group,"rotation",0) + ") scale(" + number(group,"scaleX",1) + " " +
                    number(group,"scaleY",1) + ") translate(" + (-x) + " " + (-y) + ") " + transform;
            }
            svg.append("<path fill-rule='" + rule + "' transform='" + transform + "' d='" + d + "'/>");
        }
        return image("svg+xml", svg.append("</svg>").toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    static double number(Element e, String key, double fallback) {
        return attr(e,key).isEmpty() ? fallback : Double.parseDouble(attr(e,key));
    }

    void run(Path output) throws Exception {
        var props = new Properties();
        String name = read("app.properties", "app.name and app.id", file -> {
            try (var reader = Files.newBufferedReader(file)) { props.load(reader); }
            for (String key : List.of("app.name","app.id"))
                if (props.getProperty(key,"").isBlank()) throw new IOException("missing " + key);
            return props.getProperty("app.name").replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");
        });
        String icon = read("icon.png", "opaque square PNG, 1024 to 8192 px", BrandPreview::launcher);
        String mark = read("icons/Mark.svg", "square SVG starting at 0 0 with paths or circles", this::mark);
        String notification = read("android/res/drawable/ic_notification.xml", "single-color 24 dp vector on a 24 × 24 viewport", BrandPreview::notification);
        var defaults = new Properties();
        if (Files.isRegularFile(Path.of("config/app.properties"))) {
            try (var reader = Files.newBufferedReader(Path.of("config/app.properties"))) { defaults.load(reader); }
        }
        String primary = props.getProperty("theme.primary", defaults.getProperty("theme.primary","#0095F6"));
        if (primary.isBlank()) primary = "#FFFFFF";
        if (!COLOR.matcher(primary).matches()) errors.add(folder.resolve("app.properties") + " — expected theme.primary=#RRGGBB");
        String bg = props.getProperty("theme.icon.background","#FFFFFF");
        if (!COLOR.matcher(bg).matches()) errors.add(folder.resolve("app.properties") + " — expected theme.icon.background=#RRGGBB");
        if (!errors.isEmpty()) throw new IOException(String.join("\n", errors));
        String html = """
            <!doctype html><html lang="en"><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'">
            <title>Brand preview</title>
            <style>
            *{box-sizing:border-box}body{background:#eceeea;color:#1c2925;font:16px system-ui;margin:0}
            main{max-width:910px;margin:auto;padding:5vw 20px}h1{font-size:36px;letter-spacing:-1px;margin:0 0 24px}
            section{border-radius:22px;margin-bottom:16px;padding:25px;background:white}
            h2{font-size:15px;margin:0 0 24px}article{display:grid;grid-template-columns:repeat(auto-fit,minmax(140px,1fr));gap:20px}
            figure{margin:0;text-align:center;display:grid;justify-items:center;gap:14px}figcaption,p{font-size:14px;opacity:.75}
            .tile,.mask{width:112px;height:112px;overflow:hidden;border-radius:26px}
            .mask{display:grid;place-items:center;background:BG;position:relative}.circle{border-radius:50%}.mask img{width:66.6%}
            .guide::after{content:"";position:absolute;inset:16.7%;border:1px dashed #ff9c52;border-radius:50%}
            .dark{background:#101312;color:white}.sample{display:flex;align-items:center;justify-content:center;height:56px;gap:8px}
            .sample img{width:26px}.welcome{background:black;width:100%;border-radius:13px}
            .dark .alert{filter:invert(1)}
            .mark{height:26px;width:26px;MARKSTYLE}.welcome .mark{width:44px;height:44px}
            .sample strong{font-size:19px}.sample small{font-size:14px}
            </style>
            <main><h1>NAME</h1><section><h2>App icon</h2><article>
            <figure><img class="tile" src="ICON" alt=""><figcaption>iPhone</figcaption></figure>
            <figure><div class="mask circle"><img src="ICON" alt=""></div><figcaption>Round</figcaption></figure>
            <figure><div class="mask"><img src="ICON" alt=""></div><figcaption>Rounded square</figcaption></figure>
            <figure><div class="mask circle guide"><img src="ICON" alt=""></div><figcaption>Safe area</figcaption></figure>
            </article><p>Keep the main shape inside the dotted circle. Check the edge against the background.</p></section>
            ROWS</main></html>
            """;
        String row = """
            <section class="MODE"><h2>THEME</h2><article>
            <figure><div class="sample welcome"><span class="mark"></span></div><figcaption>Welcome</figcaption></figure>
            <figure><div class="sample"><span class="mark"></span><strong>NAME</strong></div><figcaption>Header</figcaption></figure>
            <figure><div class="sample"><img class="alert" src="ALERT" alt=""><small>NAME</small></div><figcaption>Android alert</figcaption></figure>
            </article></section>
            """;
        var style = multiColor ? "background:center / contain no-repeat url(" + mark + ")" :
            "background:" + primary + ";-webkit-mask:center / contain no-repeat url(" + mark + ");mask:center / contain no-repeat url(" + mark + ")";
        Files.writeString(output, html.replace("BG",bg).replace("ROWS",row.replace("MODE","").replace("THEME","Light") +
            row.replace("MODE","dark").replace("THEME","Dark")).replace("ICON",icon).replace("MARKSTYLE",style)
            .replace("ALERT",notification).replace("NAME",name));
        System.out.println(output.toAbsolutePath());
    }

    public static void main(String[] args) {
        if (args.length != 2) { System.err.println("Usage: java tools/BrandPreview.java FOLDER OUTPUT.html"); System.exit(1); }
        try { new BrandPreview(Path.of(args[0])).run(Path.of(args[1])); }
        catch (Exception e) { System.err.println(e.getMessage()); System.exit(1); }
    }
}
