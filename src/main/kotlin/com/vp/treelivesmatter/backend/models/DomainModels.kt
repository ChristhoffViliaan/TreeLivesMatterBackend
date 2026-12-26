package com.vp.treelivesmatter.backend.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class Organizer(
    val id: String,
    val name: String,
    val isVerified: Boolean,
    val instagramUrl: String? = null,
    val focusArea: String? = null
)

@Serializable
data class TreeSpecies(
    val id: String,
    val name: String,
    val scientificName: String,
    val description: String,
    val co2KgPerYear: Double,
    val growthMinMetersPerYear: Double,
    val growthMaxMetersPerYear: Double
)

@Serializable
data class CampaignUpdate(
    val id: String,
    val title: String,
    val description: String,
    val postedAtEpochMillis: Long
)

@Serializable
enum class CampaignCategory { FOREST, COASTAL, URBAN }

@Serializable
enum class CampaignStatus { DRAFT, PENDING_REVIEW, ACTIVE, PAUSED, COMPLETED, REJECTED }

@Serializable
data class Campaign(
    val id: String,
    val title: String,
    val description: String,
    val location: String,
    val category: CampaignCategory,
    val imageUrl: String?,
    val organizer: Organizer,
    val isLandVerified: Boolean,
    val species: List<TreeSpecies>,
    val pricePerTree: Long,
    val pointsPerTree: Int,
    val targetTreeCount: Int,
    val fundedTreeCount: Int,
    val plantedTreeCount: Int,
    val status: CampaignStatus,
    val submittedAtEpochMillis: Long?,
    val approvedAtEpochMillis: Long?,
    val startsAtEpochMillis: Long,
    val endsAtEpochMillis: Long,
    @Transient val reservedTreeCount: Int = 0,
    val updates: List<CampaignUpdate> = emptyList()
) {
    val remainingTreeCount: Int
        get() = (targetTreeCount - fundedTreeCount).coerceAtLeast(0)

    val fundedPercent: Int
        get() = if (targetTreeCount == 0) 0 else ((fundedTreeCount.toLong() * 100L) / targetTreeCount).toInt().coerceIn(0, 100)
}

@Serializable
enum class DonationStatus { PENDING_PAYMENT, PAID, CANCELLED, FAILED }

@Serializable
data class Donation(
    val id: String,
    val donorUserId: String,
    val campaignId: String,
    val treeCount: Int,
    val pricePerTree: Long,
    val totalAmount: Long,
    val treePlantingShare: Long,
    val platformFeeShare: Long,
    val leafPointsEarned: Int,
    val co2ImpactKgPerYear: Long,
    val status: DonationStatus = DonationStatus.PENDING_PAYMENT,
    val createdAtEpochMillis: Long,
    val paidAtEpochMillis: Long? = null
)

@Serializable
enum class PaymentMethod { QRIS, E_WALLET, BANK_TRANSFER, CARD, OTHER }

@Serializable
enum class PaymentStatus { PENDING, PAID, FAILED, EXPIRED, CANCELLED }

@Serializable
data class Payment(
    val id: String,
    val donationId: String,
    val amount: Long,
    val method: PaymentMethod,
    val status: PaymentStatus = PaymentStatus.PENDING,
    val providerName: String? = null,
    val providerTransactionId: String? = null,
    val qrCodeUrl: String? = null,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long? = null,
    val paidAtEpochMillis: Long? = null,
    val reviewedByUserId: String? = null,
    val reviewedAtEpochMillis: Long? = null,
    val reviewNote: String? = null
)

@Serializable
enum class TreeStatus { PLANNED, PLANTED, GROWING, NEEDS_ATTENTION, DEAD }

@Serializable
data class FundedTree(
    val id: String,
    val donationId: String,
    val campaignId: String,
    val ownerUserId: String,
    val treeType: String,
    val status: TreeStatus = TreeStatus.PLANNED,
    val plantedAtEpochMillis: Long? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val imageUrl: String? = null,
    val lastUpdatedAtEpochMillis: Long? = null
)

@Serializable
data class TreeUpdate(
    val id: String,
    val treeId: String,
    val status: TreeStatus,
    val message: String,
    val recordedAtEpochMillis: Long,
    val imageUrl: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
)

@Serializable
enum class LeafPointTransactionType { EARNED, REDEEMED, EXPIRED, ADJUSTED }

@Serializable
data class LeafPointTransaction(
    val id: String,
    val userId: String,
    val pointsChange: Int,
    val type: LeafPointTransactionType,
    val description: String,
    val donationId: String? = null,
    val rewardId: String? = null,
    val expiresAtEpochMillis: Long? = null,
    val createdAtEpochMillis: Long
)

@Serializable
enum class LeafRewardType { PHYSICAL, DIGITAL }

@Serializable
data class LeafReward(
    val id: String,
    val name: String,
    val description: String,
    val imageUrl: String?,
    val costPoints: Int,
    val type: LeafRewardType,
    val isLimited: Boolean = false
)

@Serializable
data class UserConsent(
    val termsVersion: String? = null,
    val termsAcceptedAtEpochMillis: Long? = null,
    val privacyPolicyVersion: String? = null,
    val privacyPolicyAcceptedAtEpochMillis: Long? = null
) {
    val hasAcceptedTermsAndPrivacy: Boolean
        get() = termsAcceptedAtEpochMillis != null && privacyPolicyAcceptedAtEpochMillis != null
}

@Serializable
data class UserProfile(
    val id: String,
    val displayName: String,
    val profileImageUri: String? = null,
    val leafPointsBalance: Int = 0,
    val totalTreesFunded: Int = 0,
    val totalDonatedAmount: Long = 0L,
    val consent: UserConsent = UserConsent(),
    val isAdmin: Boolean = false
)
