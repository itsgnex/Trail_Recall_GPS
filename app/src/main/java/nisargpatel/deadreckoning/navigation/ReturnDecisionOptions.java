package nisargpatel.deadreckoning.navigation;

public class ReturnDecisionOptions {
    private final String savedBranchId;
    private final String savedDirection;
    private final double savedBearing;
    private final String alternateBranchId;
    private final String alternateDirection;
    private final double alternateBearing;
    private final double incomingBearing;
    private final double signedAngle;
    private final Double savedEtaMinutes;
    private final Double alternateEtaMinutes;
    private final String recommendationText;

    public ReturnDecisionOptions(String savedBranchId,
                                 String savedDirection,
                                 double savedBearing,
                                 String alternateBranchId,
                                 String alternateDirection,
                                 double alternateBearing,
                                 double incomingBearing,
                                 double signedAngle,
                                 Double savedEtaMinutes,
                                 Double alternateEtaMinutes,
                                 String recommendationText) {
        this.savedBranchId = savedBranchId;
        this.savedDirection = savedDirection;
        this.savedBearing = savedBearing;
        this.alternateBranchId = alternateBranchId;
        this.alternateDirection = alternateDirection;
        this.alternateBearing = alternateBearing;
        this.incomingBearing = incomingBearing;
        this.signedAngle = signedAngle;
        this.savedEtaMinutes = savedEtaMinutes;
        this.alternateEtaMinutes = alternateEtaMinutes;
        this.recommendationText = recommendationText;
    }

    public String getSavedBranchId() {
        return savedBranchId;
    }

    public String getSavedDirection() {
        return savedDirection;
    }

    public double getSavedBearing() {
        return savedBearing;
    }

    public String getAlternateBranchId() {
        return alternateBranchId;
    }

    public String getAlternateDirection() {
        return alternateDirection;
    }

    public double getAlternateBearing() {
        return alternateBearing;
    }

    public double getIncomingBearing() {
        return incomingBearing;
    }

    public double getSignedAngle() {
        return signedAngle;
    }

    public Double getSavedEtaMinutes() {
        return savedEtaMinutes;
    }

    public Double getAlternateEtaMinutes() {
        return alternateEtaMinutes;
    }

    public String getRecommendationText() {
        return recommendationText;
    }
}
