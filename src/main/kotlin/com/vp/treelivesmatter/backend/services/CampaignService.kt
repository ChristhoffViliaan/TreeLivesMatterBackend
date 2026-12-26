package com.vp.treelivesmatter.backend.services

import com.vp.treelivesmatter.backend.models.Campaign
import com.vp.treelivesmatter.backend.repositories.BackendRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CampaignService(private val repository: BackendRepository) {
    suspend fun listActive(): List<Campaign> = withContext(Dispatchers.IO) {
        repository.listCampaigns(activeOnly = true)
    }

    suspend fun getById(id: String): Campaign? = withContext(Dispatchers.IO) {
        repository.getCampaign(id)
    }

    suspend fun listForAdmin(adminUserId: String): List<Campaign> = withContext(Dispatchers.IO) {
        repository.listCampaignsForAdmin(adminUserId)
    }

    suspend fun create(adminUserId: String, campaign: Campaign): Campaign = withContext(Dispatchers.IO) {
        repository.createCampaign(adminUserId, campaign)
    }

    suspend fun update(adminUserId: String, campaignId: String, campaign: Campaign): Campaign = withContext(Dispatchers.IO) {
        repository.updateCampaign(adminUserId, campaignId, campaign)
    }

    suspend fun submit(adminUserId: String, campaignId: String): Campaign = withContext(Dispatchers.IO) {
        repository.submitCampaign(adminUserId, campaignId)
    }

    suspend fun approve(adminUserId: String, campaignId: String): Campaign = withContext(Dispatchers.IO) {
        repository.approveCampaign(adminUserId, campaignId)
    }

    suspend fun reject(adminUserId: String, campaignId: String): Campaign = withContext(Dispatchers.IO) {
        repository.rejectCampaign(adminUserId, campaignId)
    }

    suspend fun addUpdate(adminUserId: String, campaignId: String, title: String, description: String): Campaign = withContext(Dispatchers.IO) {
        repository.addCampaignUpdate(adminUserId, campaignId, title, description)
    }
}
