package com.vp.treelivesmatter.backend.services

import com.vp.treelivesmatter.backend.models.FundedTree
import com.vp.treelivesmatter.backend.models.TreeUpdate
import com.vp.treelivesmatter.backend.repositories.BackendRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TreeService(private val repository: BackendRepository) {
    suspend fun listForUser(userId: String): List<FundedTree> = withContext(Dispatchers.IO) {
        repository.treesForUser(userId)
    }

    suspend fun updates(userId: String, treeId: String): List<TreeUpdate> = withContext(Dispatchers.IO) {
        repository.treeUpdates(userId, treeId)
    }
}
