package com.vp.treelivesmatter.backend.services

import com.vp.treelivesmatter.backend.models.Campaign
import com.vp.treelivesmatter.backend.repositories.BackendRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CampaignService(private val repository: BackendRepository) {
    suspend fun listActive(): List<Campaign> = withContext(Dispatchers.IO) { repository.listCampaigns(activeOnly = true) }
    suspend fun getById(id: String): Campaign? = withContext(Dispatchers.IO) { repository.getCampaign(id) }
}
