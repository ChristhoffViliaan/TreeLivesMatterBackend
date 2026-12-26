package com.vp.treelivesmatter.backend.services

import com.vp.treelivesmatter.backend.models.*
import com.vp.treelivesmatter.backend.repositories.BackendRepository
import com.vp.treelivesmatter.backend.validation.RequestValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DonationService(private val repository: BackendRepository) {
    suspend fun create(userId: String, request: CreateDonationRequest): CreateDonationResponse = withContext(Dispatchers.IO) {
        val created = repository.createDonation(userId, request)
        val donation = created.donation
        CreateDonationResponse(
            donation = donation,
            payment = created.payment,
            campaignBreakdown = DonationBreakdownResponse(
                treeCount = donation.treeCount,
                totalAmount = donation.totalAmount,
                treePlantingShare = donation.treePlantingShare,
                platformFeeShare = donation.platformFeeShare,
                leafPointsEarned = donation.leafPointsEarned,
                co2ImpactKgPerYear = donation.co2ImpactKgPerYear
            )
        )
    }

    suspend fun list(userId: String): List<Donation> = withContext(Dispatchers.IO) { repository.listDonations(userId) }

    suspend fun get(userId: String, donationId: String): Donation = withContext(Dispatchers.IO) {
        repository.getDonation(userId, donationId) ?: throw ApiException(404, "Donation not found")
    }

    suspend fun payment(userId: String, paymentId: String): PaymentWithDonation = withContext(Dispatchers.IO) {
        repository.getPayment(userId, paymentId) ?: throw ApiException(404, "Payment not found")
    }

    suspend fun paymentForDonation(userId: String, donationId: String): PaymentWithDonation = withContext(Dispatchers.IO) {
        repository.getPaymentForDonation(userId, donationId) ?: throw ApiException(404, "Payment not found")
    }

    suspend fun pendingAdminReviews(adminUserId: String): List<PendingPaymentReview> = withContext(Dispatchers.IO) {
        if (!repository.isAdmin(adminUserId)) throw ApiException(403, "Administrator access required")
        repository.listPendingPaymentReviews()
    }

    suspend fun approvePayment(adminUserId: String, paymentId: String, note: String?): PaymentReviewResult = withContext(Dispatchers.IO) {
        repository.reviewPaymentAsAdmin(
            paymentId = paymentId,
            adminUserId = adminUserId,
            approve = true,
            note = RequestValidation.validateReviewNote(note)
        )
    }

    suspend fun rejectPayment(adminUserId: String, paymentId: String, note: String?): PaymentReviewResult = withContext(Dispatchers.IO) {
        repository.reviewPaymentAsAdmin(
            paymentId = paymentId,
            adminUserId = adminUserId,
            approve = false,
            note = RequestValidation.validateReviewNote(note)
        )
    }
}
