package org.bensam.touristry.tourism.experience;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import org.bensam.touristry.tourism.VisitResult;

import java.util.List;
import java.util.UUID;

public record ExperienceVisit(
        UUID experienceUUID,
        float budgetRemaining,
        List<ExperienceTarget> remainingTargets,
        int targetsCompleted,
        int totalTargets,
        VisitResult result,
        boolean hasReviewed
) {
    public static final Codec<ExperienceVisit> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("experience_uuid").forGetter(ExperienceVisit::experienceUUID),
            Codec.FLOAT.fieldOf("budget_remaining").forGetter(ExperienceVisit::budgetRemaining),
            ExperienceTarget.CODEC.listOf().fieldOf("remaining_targets").forGetter(ExperienceVisit::remainingTargets),
            Codec.INT.fieldOf("targets_completed").forGetter(ExperienceVisit::targetsCompleted),
            Codec.INT.fieldOf("total_targets").forGetter(ExperienceVisit::totalTargets),
            VisitResult.CODEC.fieldOf("result").forGetter(ExperienceVisit::result),
            Codec.BOOL.fieldOf("has_reviewed").forGetter(ExperienceVisit::hasReviewed)
    ).apply(instance, ExperienceVisit::new));

    public boolean allTargetsCompleted() {
        return this.targetsCompleted == this.totalTargets;
    }

    public ExperienceVisit withResult(VisitResult result) {
        return new ExperienceVisit(
                this.experienceUUID(),
                this.budgetRemaining(),
                this.remainingTargets(),
                this.targetsCompleted(),
                this.totalTargets(),
                result,
                this.hasReviewed()
        );
    }

    public ExperienceVisit withReviewed() {
        return new ExperienceVisit(
                this.experienceUUID(),
                this.budgetRemaining(),
                this.remainingTargets(),
                this.targetsCompleted(),
                this.totalTargets(),
                this.result(),
                true
        );
    }

    public ExperienceVisit withTargets(List<ExperienceTarget> targets) {
        return new ExperienceVisit(
                this.experienceUUID(),
                this.budgetRemaining(),
                targets,
                this.targetsCompleted(),
                this.totalTargets(),
                this.result(),
                this.hasReviewed()
        );
    }
}
