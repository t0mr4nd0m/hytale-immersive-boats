import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

final class GenerateFoamOpacity {

    private static final String SPAWNER_EXTENSION = ".particlespawner";
    private static final String SYSTEM_EXTENSION = ".particlesystem";
    private static final Path PARTICLES = Path.of("Server", "Particles", "ImmersiveBoats");
    private static final Pattern OPACITY = Pattern.compile("(\\\"Opacity\\\"\\s*:\\s*)([0-9]+(?:\\.[0-9]+)?)");

    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[0]).resolve(PARTICLES);
        Path output = Path.of(args[1]).resolve(PARTICLES);
        generate(source, output, "ImmersiveBoats_Boat_Wake",
                List.of("ImmersiveBoats_Boat_Foam", "ImmersiveBoats_Boat_Wake_Splash"));
        generate(source, output, "ImmersiveBoats_Boat_Ground_Trail", List.of("ImmersiveBoats_Boat_Ground_Trail"));
    }

    private static void generate(Path source, Path output, String effect, List<String> spawnerIds) throws Exception {
        Path spawners = output.resolve("Spawners");
        Files.createDirectories(spawners);
        var originals = new String[spawnerIds.size()];
        for (int i = 0; i < spawnerIds.size(); i++) {
            String id = spawnerIds.get(i);
            originals[i] = Files.readString(source.resolve("Spawners").resolve(id + SPAWNER_EXTENSION));
            if (!OPACITY.matcher(originals[i]).find()) {
                throw new IllegalStateException("Could not find opacity in " + id);
            }
        }
        String system = Files.readString(source.resolve(effect + SYSTEM_EXTENSION));
        for (int percent = 1; percent < 100; percent++) {
            BigDecimal ratio = BigDecimal.valueOf(percent, 2);
            String variant = system;
            for (int i = 0; i < spawnerIds.size(); i++) {
                String id = spawnerIds.get(i);
                String variantId = id + "_" + percent;
                String spawner = OPACITY.matcher(originals[i]).replaceAll(match -> match.group(1)
                        + new BigDecimal(match.group(2)).multiply(ratio).stripTrailingZeros().toPlainString());
                Files.writeString(spawners.resolve(variantId + SPAWNER_EXTENSION), spawner);
                variant = variant.replace("\"" + id + "\"", "\"" + variantId + "\"");
            }
            Files.writeString(output.resolve(effect + "_" + percent + SYSTEM_EXTENSION), variant);
        }
    }
}
