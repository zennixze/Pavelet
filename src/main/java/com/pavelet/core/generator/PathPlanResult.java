package com.pavelet.core.generator;

import com.pavelet.economy.InventoryValidator;

/**
 * Encapsulates the outcome of spline path generation and pre-validation.
 */
public record PathPlanResult(
        boolean success,
        PathBuildTask task,
        InventoryValidator.ValidationResult validationResult,
        InventoryValidator.ToolDurabilityValidation durabilityValidation,
        String errorMessage
) {

    public static PathPlanResult success(PathBuildTask task) {
        return new PathPlanResult(true, task, null, null, null);
    }

    public static PathPlanResult failure(String errorMessage) {
        return new PathPlanResult(false, null, null, null, errorMessage);
    }

    public static PathPlanResult insufficientMaterials(InventoryValidator.ValidationResult validationResult) {
        return new PathPlanResult(false, null, validationResult, null, "Insufficient materials in inventory");
    }

    public static PathPlanResult insufficientDurability(InventoryValidator.ToolDurabilityValidation durabilityValidation) {
        return new PathPlanResult(false, null, null, durabilityValidation, "Insufficient tool durability");
    }
}
