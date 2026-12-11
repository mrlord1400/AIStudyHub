import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reproducible-build check for the NetBeans project (T6.7), run by build-check.sh:
 * nbproject/project.properties has no duplicate keys, no absolute or machine-specific path, every jar of
 * javac.classpath exists inside the repository, and every ${...} used by nbproject/project.xml is defined.
 * Prints the resolved javac.classpath (absolute paths, File.pathSeparator) on stdout; problems go to stderr, exit 1.
 */
public class BuildCheck {

    public static void main(String[] args) throws IOException {
        File root = new File(args[0]).getCanonicalFile();
        File propsFile = new File(root, "nbproject/project.properties");
        List<String> problems = new ArrayList<>();

        // duplicate keys: Ant keeps the FIRST definition, NetBeans the LAST, so a duplicate means two different builds
        Set<String> seen = new HashSet<>();
        for (String line : Files.readAllLines(propsFile.toPath(), StandardCharsets.UTF_8)) {
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(" ") || line.startsWith("\t") || !line.contains("=")) {
                continue;
            }
            String key = line.substring(0, line.indexOf('=')).trim();
            if (!seen.add(key)) {
                problems.add("duplicate key in project.properties: " + key);
            }
        }

        Properties props = new Properties();
        try (InputStreamReader in = new InputStreamReader(new FileInputStream(propsFile), StandardCharsets.UTF_8)) {
            props.load(in);
        }

        for (String key : props.stringPropertyNames()) {
            if (key.startsWith("file.reference.")) {
                String v = props.getProperty(key);
                if (v.matches("(?i)^[a-z]:.*") || v.startsWith("/") || v.contains("..")) {
                    problems.add(key + " is not a path inside the repository: " + v);
                }
            }
        }

        String cp = resolve(props.getProperty("javac.classpath"), props, problems);
        List<String> jars = new ArrayList<>();
        if (cp == null || cp.trim().isEmpty()) {
            problems.add("javac.classpath is empty");
        } else {
            for (String entry : cp.split(":")) {
                if (entry.trim().isEmpty()) {
                    continue;
                }
                File f = new File(root, entry.trim());
                if (!f.isFile()) {
                    problems.add("javac.classpath entry does not exist in the repository: " + entry);
                } else {
                    jars.add(f.getPath());
                }
            }
        }

        // test classpath (T7.1): the same rule; ${build.classes.dir} is build output, not a committed file
        String testCp = resolve(props.getProperty("javac.test.classpath"), props, problems);
        String classesDir = resolve(props.getProperty("build.classes.dir"), props, problems);
        List<String> testJars = new ArrayList<>();
        for (String entry : (testCp == null ? "" : testCp).split(":")) {
            if (entry.trim().isEmpty() || entry.trim().equals(classesDir)) {
                continue;
            }
            File f = new File(root, entry.trim());
            if (!f.isFile()) {
                problems.add("javac.test.classpath entry does not exist in the repository: " + entry);
            } else {
                testJars.add(f.getPath());
            }
        }

        // every ${key} in project.xml must exist (a missing one makes NetBeans drop the library silently)
        String xml = new String(Files.readAllBytes(new File(root, "nbproject/project.xml").toPath()), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("\\$\\{([^}]+)\\}").matcher(xml);
        while (m.find()) {
            String key = m.group(1);
            if (key.startsWith("file.reference.") && props.getProperty(key) == null) {
                problems.add("project.xml uses ${" + key + "} which project.properties does not define");
            }
        }

        if (!problems.isEmpty()) {
            for (String p : problems) {
                System.err.println("BUILD-CHECK FAIL: " + p);
            }
            System.exit(1);
        }
        System.err.println("   ok: " + jars.size() + " jars on javac.classpath, " + testJars.size()
                + " on javac.test.classpath, all inside the repository");
        // line 1: javac.classpath, line 2: javac.test.classpath
        System.out.println(String.join(File.pathSeparator, jars));
        System.out.println(String.join(File.pathSeparator, testJars));
    }

    private static String resolve(String value, Properties props, List<String> problems) {
        if (value == null) {
            return null;
        }
        Matcher m = Pattern.compile("\\$\\{([^}]+)\\}").matcher(value);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String v = props.getProperty(m.group(1));
            if (v == null) {
                problems.add("undefined property ${" + m.group(1) + "}");
                v = "";
            }
            m.appendReplacement(out, Matcher.quoteReplacement(resolve(v, props, problems)));
        }
        m.appendTail(out);
        return out.toString();
    }
}
