import java.util.jar.JarFile;

class VerifyJar {
    public static void main(String[] args) throws Exception {
        try (JarFile jar = new JarFile(args[0])) {
            var manifest = jar.getManifest();
            if (manifest == null) {
                throw new IllegalStateException("Missing META-INF/MANIFEST.MF");
            }
            var attributes = manifest.getMainAttributes();
            checkClass(jar, "Main-Class", attributes.getValue("Main-Class"),
                    "org.springframework.boot.loader.launch.JarLauncher", "");
            checkClass(jar, "Start-Class", attributes.getValue("Start-Class"),
                    "app.GymApplication", "BOOT-INF/classes/");
        }
    }

    private static void checkClass(JarFile jar, String key, String actual, String expected, String prefix) {
        if (!expected.equals(actual)) {
            throw new IllegalStateException(key + " must be " + expected + ", got " + actual);
        }
        String path = prefix + actual.replace('.', '/') + ".class";
        var entry = jar.getJarEntry(path);
        if (entry == null || entry.getSize() == 0) {
            throw new IllegalStateException("Missing or empty class: " + path);
        }
        System.out.println(key + ": " + actual);
    }
}
