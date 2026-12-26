package com.vp.treelivesmatter.backend.models

import kotlinx.serialization.Serializable

@Serializable
data class ErrorResponse(val error: String)

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val displayName: String
)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class AuthResponse(val accessToken: String, val user: UserProfile)

@Serializable
data class ProfileUpdateRequest(
    val displayName: String,
    val profileImageUri: String? = null,
    val clearProfileImage: Boolean = false,
    val consent: UserConsent? = null
)

@Serializable
data class CreateDonationRequest(
    val campaignId: String,
    val treeCount: Int,
    val paymentMethod: PaymentMethod = PaymentMethod.OTHER
)

@Serializable
data class CreateDonationResponse(
    val donation: Donation,
    val payment: Payment,
    val campaignBreakdown: DonationBreakdownResponse
)

@Serializable
data class DonationBreakdownResponse(
    val treeCount: Int,
    val totalAmount: Long,
    val treePlantingShare: Long,
    val platformFeeShare: Long,
    val leafPointsEarned: Int,
    val co2ImpactKgPerYear: Long
)

@Serializable
data class PaymentWithDonation(val payment: Payment, val donation: Donation)

@Serializable
data class LeafPointBalanceResponse(val balance: Int)

@Serializable
data class RedeemRewardResponse(
    val reward: LeafReward,
    val pointsSpent: Int,
    val remainingBalance: Int,
    val transaction: LeafPointTransaction
)


@Serializable
data class PaymentReviewRequest(val note: String? = null)

@Serializable
data class PaymentReviewResult(
    val paymentWithDonation: PaymentWithDonation,
    val changed: Boolean
)

@Serializable
data class PendingPaymentReview(
    val paymentWithDonation: PaymentWithDonation,
    val donorEmail: String,
    val donorDisplayName: String,
    val campaignTitle: String
)

@Serializable
data class CreateCampaignUpdateRequest(
    val title: String,
    val description: String
)

