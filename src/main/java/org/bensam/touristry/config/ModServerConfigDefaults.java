package org.bensam.touristry.config;

public final class ModServerConfigDefaults {
    private ModServerConfigDefaults() {}

    public static ModServerConfig create() {
        return new ModServerConfig(
                ModServerConfig.CURRENT_VERSION,
                new TourismManagerConfig(
                        Verbosity.LEVEL_2_DIAGNOSTICS,
                        20,
                        2000,
                        9000,
                        2,
                        12,
                        100
                ),
                new TouristEntityConfig(
                        Verbosity.LEVEL_2_DIAGNOSTICS,
                        500
                )
        );
    }
}
