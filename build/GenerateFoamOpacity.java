import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

final class GenerateFoamOpacity {

    private static final String SPAWNER_EXTENSION = ".particlespawner";
    private static final String SYSTEM_EXTENSION = ".particlesystem";
    private static final Path PARTICLES = Path.of("Server", "Particles", "ImmersiveBoats");
    private static final String TRAIL = "ImmersiveBoats_Boat_Ground_Trail";
    private static final Path TEXTURES = Path.of("Common", "Particles", "Textures", "ImmersiveBoats");
    private static final int INSET = 4;
    private static final Pattern OPACITY = Pattern.compile("(\\\"Opacity\\\"\\s*:\\s*)([0-9]+(?:\\.[0-9]+)?)");

    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[0]).resolve(PARTICLES);
        Path output = Path.of(args[1]).resolve(PARTICLES);
        generate(source, output, "ImmersiveBoats_Boat_Wake",
                List.of("ImmersiveBoats_Boat_Foam", "ImmersiveBoats_Boat_Wake_Splash"));
        generate(source, output, TRAIL, List.of(TRAIL));
        var assets = Path.of(args[1]);
        Files.createDirectories(assets.resolve(TEXTURES));
        // Move each half of the original mud artwork inward without stretching either groove.
        var mud = ImageIO.read(Path.of(args[0]).resolve(TEXTURES).resolve("Boat_Ground_Trail.png").toFile());
        var tracks = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 32; y++) {
            for (int x = INSET; x < 32 - INSET; x++) {
                tracks.setRGB(x, y, mud.getRGB(x < 16 ? x - INSET : x + INSET, y));
            }
        }
        ImageIO.write(tracks, "png", assets.resolve(TEXTURES).resolve("Boat_Ground_Trail_Mud.png").toFile());
        generateTrail(source, assets, "Snow", 0xACD6E8, 0xEEF4F5, 0xFFFFFF);
        generateTrail(source, assets, "Sand", 0xD39B4D, 0xFFE198, 0xFFF4C7);
        generateTrail(source, assets, "RedSand", 0x9E572B, 0xC88348, 0xFFBB73);
        generateTrail(source, assets, "Ash", 0x777467, 0xABA99A, 0xD7D6C7);
        generateTrail(source, assets, "Grass", 0x477D29, 0x78AB39, 0xB8DB65);
        generateTrail(source, assets, "Dirt", 0x83532D, 0xAC793E, 0xDEB577);
    }

    // Narrow shaded wall, shallow floor and raised lip. Leave the space between tracks transparent.
    private static void generateTrail(Path source, Path output, String material, int shadow, int floor, int lip)
            throws Exception {
        var texture = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        int[] profile = {shadow, shadow, floor, floor, lip};
        int[] strength = {45, 205, 95, 55, 190};
        int[] fade = {40, 160, 255, 255, 160, 40};
        int leftCenter = 5 + INSET - (material.equals("Dirt") ? 0 : 1);
        for (int center : new int[]{leftCenter, 26 - INSET}) {
            for (int row = 0; row < fade.length; row++) {
                for (int i = 0; i < profile.length; i++) {
                    int alpha = strength[i] * fade[row] / 255;
                    texture.setRGB(center + i - 2, 13 + row, (alpha << 24) | profile[i]);
                }
            }
        }
        var filename = "Boat_Ground_Trail_" + material + ".png";
        ImageIO.write(texture, "png", output.resolve(TEXTURES).resolve(filename).toFile());
        var particles = output.resolve(PARTICLES);
        var tinted = TRAIL + "_" + material;
        var spawner = Files.readString(source.resolve("Spawners").resolve(TRAIL + SPAWNER_EXTENSION));
        Files.writeString(particles.resolve("Spawners").resolve(tinted + SPAWNER_EXTENSION),
                spawner.replace("Boat_Ground_Trail_Mud.png", filename));
        var system = Files.readString(source.resolve(TRAIL + SYSTEM_EXTENSION));
        Files.writeString(particles.resolve(tinted + SYSTEM_EXTENSION), system.replace(TRAIL, tinted));
        generate(particles, particles, tinted, List.of(tinted));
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
