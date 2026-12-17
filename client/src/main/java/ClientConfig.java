/** Reads and validates dashboard configuration from environment variables. */
public final class ClientConfig {
    private ClientConfig() {}

    public static String require(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Set the " + name + " environment variable");
        return value.trim();
    }

    public static WarningRegion warningRegion() {
        String bounds = System.getenv().getOrDefault("WARNING_REGION", "-0.25,0.25,-0.2,0.2,0.4,0.75");
        return parseWarningRegion(bounds);
    }

    static WarningRegion parseWarningRegion(String bounds) {
        String[] values = bounds.split(",", -1);
        if (values.length != 6) throw new IllegalArgumentException("WARNING_REGION must contain six comma-separated bounds");
        try {
            return new WarningRegion(Double.parseDouble(values[0].trim()), Double.parseDouble(values[1].trim()),
                Double.parseDouble(values[2].trim()), Double.parseDouble(values[3].trim()),
                Double.parseDouble(values[4].trim()), Double.parseDouble(values[5].trim()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("WARNING_REGION must contain numeric bounds", e);
        }
    }
}
