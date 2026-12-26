package com.vp.treelivesmatter.backend.services

import com.vp.treelivesmatter.backend.models.*
import com.vp.treelivesmatter.backend.repositories.BackendRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LeafPointService(private val repository: BackendRepository) {
    suspend fun transactions(userId: String): List<LeafPointTransaction> = withContext(Dispatchers.IO) {
        repository.pointTransactions(userId)
    }

    suspend fun balance(userId: String): LeafPointBalanceResponse = withContext(Dispatchers.IO) {
        LeafPointBalanceResponse(repository.pointBalance(userId))
    }

    suspend fun rewards(): List<LeafReward> = withContext(Dispatchers.IO) { repository.listRewards() }

    suspend fun redeem(userId: String, rewardId: String): RedeemRewardResponse = withContext(Dispatchers.IO) {
        repository.redeemReward(userId, rewardId)
    }
}
