package org.bensam.touristry.tourism;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;
import org.bensam.touristry.config.Verbosity;

import java.util.Locale;

public enum VisitResult implements StringRepresentable {
    NO_RESULT(0.0, 0.0, Verbosity.LEVEL_2_DIAGNOSTICS),
    ARRIVED(0.0, 0.0, Verbosity.LEVEL_2_DIAGNOSTICS),
    GOOD(1.0, 1.0, Verbosity.LEVEL_2_DIAGNOSTICS),
    GREAT(2.0, 2.0, Verbosity.LEVEL_2_DIAGNOSTICS),
    UNFAVORABLE(-1.5, -1.0, Verbosity.LEVEL_2_DIAGNOSTICS),
    FAILED_SPAWN(-1.0, 0.0, Verbosity.LEVEL_2_DIAGNOSTICS),
    LOST(-1.5, -1.0, Verbosity.LEVEL_2_DIAGNOSTICS),
    CLOSED_EARLY(-1.5, -1.0, Verbosity.LEVEL_2_DIAGNOSTICS),
    UNAFFORDABLE(-0.25, -0.25, Verbosity.LEVEL_2_DIAGNOSTICS),
    PAYMENT_FAILED(-0.5, -0.5, Verbosity.LEVEL_2_DIAGNOSTICS),
    HURT_EN_ROUTE(-2.0, -2.0, Verbosity.MINOR_EVENTS),
    HURT_ON_PREMISES(-4.0, -2.0, Verbosity.MINOR_EVENTS),
    KILLED_EN_ROUTE(-3.0, 0.0, Verbosity.MAJOR_EVENTS),
    KILLED_ON_PREMISES(-9.0, 0.0, Verbosity.MAJOR_EVENTS);

    public static final Codec<VisitResult> CODEC = StringRepresentable.fromEnum(VisitResult::values);

    private final double baseReputationDelta;
    private final Verbosity logLevel;
    private final double moodDelta;

    VisitResult(double baseReputationDelta, double moodDelta, Verbosity logLevel) {
        this.baseReputationDelta = baseReputationDelta;
        this.moodDelta = moodDelta;
        this.logLevel = logLevel;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public double getBaseReputationDelta() {
        return this.baseReputationDelta;
    }

    public Verbosity getLogLevel() {
        return this.logLevel;
    }

    public double getMoodDelta() {
        return this.moodDelta;
    }
}
