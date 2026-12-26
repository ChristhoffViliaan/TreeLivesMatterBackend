package com.vp.treelivesmatter.backend.repositories

import com.vp.treelivesmatter.backend.config.DatabaseFactory
import com.vp.treelivesmatter.backend.models.*
import java.sql.Connection
import java.sql.ResultSet
import java.util.UUID
import com.vp.treelivesmatter.backend.validation.RequestValidation

class BackendRepository {
    data class StoredUser(val id: String, val email: String, val passwordHash: String, val profile: UserProfile, val isAdmin: Boolean)
    data class CreatedDonation(val donation: Donation, val payment: Payment)
    private data class PendingPaymentRow(
        val paymentId: String,
        val donorEmail: String,
        val donorDisplayName: String,
        val campaignTitle: String
    )

    fun findUserByEmail(email: String): StoredUser? = DatabaseFactory.read { connection ->
        connection.prepareStatement("SELECT * FROM users WHERE email = ?").use { statement ->
            statement.setString(1, email)
            statement.executeQuery().use { result -> if (result.next()) storedUser(result) else null }
        }
    }

    fun registerUser(email: String, passwordHash: String, displayName: String): StoredUser =
        DatabaseFactory.transaction { connection ->
            val id = newId()
            val now = now()
            connection.prepareStatement(
                """INSERT INTO users (id, email, password_hash, display_name, created_at_epoch_millis, updated_at_epoch_millis)
                   VALUES (?, ?, ?, ?, ?, ?)""".trimIndent()
            ).use { statement ->
                statement.setString(1, id)
                statement.setString(2, email)
                statement.setString(3, passwordHash)
                statement.setString(4, displayName)
                statement.setLong(5, now)
                statement.setLong(6, now)
                statement.executeUpdate()
            }
            findUserById(connection, id) ?: error("New user was not persisted")
        }

    fun findUserById(userId: String): StoredUser? = DatabaseFactory.read { findUserById(it, userId) }

    fun isAdmin(userId: String): Boolean = DatabaseFactory.read { connection ->
        connection.prepareStatement("SELECT is_admin FROM users WHERE id = ?").use { statement ->
            statement.setString(1, userId)
            statement.executeQuery().use { result -> result.next() && result.getBoolean("is_admin") }
        }
    }

    private fun findUserById(connection: Connection, userId: String): StoredUser? =
        connection.prepareStatement("SELECT * FROM users WHERE id = ?").use { statement ->
            statement.setString(1, userId)
            statement.executeQuery().use { result -> if (result.next()) storedUser(result) else null }
        }

    fun updateProfile(userId: String, request: ProfileUpdateRequest): UserProfile =
        DatabaseFactory.transaction { connection ->
            val current = findUserById(connection, userId)?.profile
                ?: throw ApiException(404, "User profile not found")
            val consent = request.consent ?: current.consent
            val imageUri = if (request.clearProfileImage) null else request.profileImageUri ?: current.profileImageUri
            connection.prepareStatement(
                """UPDATE users SET display_name = ?, profile_image_uri = ?, terms_version = ?,
                   terms_accepted_at_epoch_millis = ?, privacy_policy_version = ?,
                   privacy_policy_accepted_at_epoch_millis = ?, updated_at_epoch_millis = ? WHERE id = ?""".trimIndent()
            ).use { statement ->
                statement.setString(1, request.displayName.trim())
                statement.setString(2, imageUri)
                statement.setString(3, consent.termsVersion)
                statement.setNullableLong(4, consent.termsAcceptedAtEpochMillis)
                statement.setString(5, consent.privacyPolicyVersion)
                statement.setNullableLong(6, consent.privacyPolicyAcceptedAtEpochMillis)
                statement.setLong(7, now())
                statement.setString(8, userId)
                statement.executeUpdate()
            }
            findUserById(connection, userId)?.profile ?: error("Updated profile could not be loaded")
        }

    fun listCampaigns(activeOnly: Boolean): List<Campaign> = DatabaseFactory.read { connection ->
        val currentTime = now()
        val sql = if (activeOnly) "SELECT id FROM campaigns WHERE status = 'ACTIVE' AND starts_at_epoch_millis <= $currentTime AND ends_at_epoch_millis >= $currentTime ORDER BY starts_at_epoch_millis"
                  else "SELECT id FROM campaigns ORDER BY starts_at_epoch_millis"
        val ids = connection.createStatement().use { statement ->
            statement.executeQuery(sql).use { result -> buildList { while (result.next()) add(result.getString("id")) } }
        }
        ids.mapNotNull { campaignById(connection, it) }
    }

    fun getCampaign(campaignId: String): Campaign? = DatabaseFactory.read { campaignById(it, campaignId) }


    fun createCampaign(adminUserId: String, input: Campaign): Campaign =
        DatabaseFactory.transaction { connection ->
            ensureAdmin(connection, adminUserId)
            validateCampaignInput(input)
            val campaignId = input.id.trim().ifBlank { newId() }
            val organizer = input.organizer.copy(id = input.organizer.id.trim().ifBlank { newId() })
            val species = input.species.map { it.copy(id = it.id.trim().ifBlank { newId() }) }
            upsertOrganizer(connection, organizer)
            connection.prepareStatement(
                """INSERT INTO campaigns (
                    id, title, description, location, category, image_url, organizer_id, is_land_verified,
                    price_per_tree, points_per_tree, target_tree_count, funded_tree_count, reserved_tree_count,
                    planted_tree_count, status, submitted_at_epoch_millis, approved_at_epoch_millis,
                    starts_at_epoch_millis, ends_at_epoch_millis
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, 'DRAFT', NULL, NULL, ?, ?)""".trimIndent()
            ).use { statement ->
                statement.setString(1, campaignId)
                statement.setString(2, input.title.trim())
                statement.setString(3, input.description.trim())
                statement.setString(4, input.location.trim())
                statement.setString(5, input.category.name)
                statement.setString(6, input.imageUrl)
                statement.setString(7, organizer.id)
                statement.setBoolean(8, input.isLandVerified)
                statement.setLong(9, input.pricePerTree)
                statement.setInt(10, input.pointsPerTree)
                statement.setInt(11, input.targetTreeCount)
                statement.setLong(12, input.startsAtEpochMillis)
                statement.setLong(13, input.endsAtEpochMillis)
                statement.executeUpdate()
            }
            replaceCampaignSpecies(connection, campaignId, species)
            replaceCampaignUpdates(connection, campaignId, input.updates)
            campaignById(connection, campaignId) ?: error("Created campaign could not be loaded")
        }

    fun updateCampaign(adminUserId: String, campaignId: String, input: Campaign): Campaign =
        DatabaseFactory.transaction { connection ->
            ensureAdmin(connection, adminUserId)
            val exists = connection.prepareStatement("SELECT id FROM campaigns WHERE id = ? FOR UPDATE").use { statement ->
                statement.setString(1, campaignId)
                statement.executeQuery().use { it.next() }
            }
            if (!exists) throw ApiException(404, "Campaign not found")
            val current = campaignById(connection, campaignId) ?: throw ApiException(404, "Campaign not found")
            validateCampaignInput(input)
            if (input.targetTreeCount.toLong() < current.fundedTreeCount.toLong() + current.reservedTreeCount.toLong()) {
                throw ApiException(409, "Target tree count cannot be lower than funded and reserved trees")
            }
            val organizer = input.organizer.copy(id = input.organizer.id.trim().ifBlank { current.organizer.id })
            val species = input.species.map { it.copy(id = it.id.trim().ifBlank { newId() }) }
            upsertOrganizer(connection, organizer)
            connection.prepareStatement(
                """UPDATE campaigns SET title = ?, description = ?, location = ?, category = ?, image_url = ?,
                   organizer_id = ?, is_land_verified = ?, price_per_tree = ?, points_per_tree = ?,
                   target_tree_count = ?, starts_at_epoch_millis = ?, ends_at_epoch_millis = ? WHERE id = ?""".trimIndent()
            ).use { statement ->
                statement.setString(1, input.title.trim())
                statement.setString(2, input.description.trim())
                statement.setString(3, input.location.trim())
                statement.setString(4, input.category.name)
                statement.setString(5, input.imageUrl)
                statement.setString(6, organizer.id)
                statement.setBoolean(7, input.isLandVerified)
                statement.setLong(8, input.pricePerTree)
                statement.setInt(9, input.pointsPerTree)
                statement.setInt(10, input.targetTreeCount)
                statement.setLong(11, input.startsAtEpochMillis)
                statement.setLong(12, input.endsAtEpochMillis)
                statement.setString(13, campaignId)
                statement.executeUpdate()
            }
            replaceCampaignSpecies(connection, campaignId, species)
            campaignById(connection, campaignId) ?: error("Updated campaign could not be loaded")
        }

    fun listCampaignsForAdmin(adminUserId: String): List<Campaign> = DatabaseFactory.read { connection ->
        ensureAdmin(connection, adminUserId)
        val ids = connection.createStatement().use { statement ->
            statement.executeQuery("SELECT id FROM campaigns ORDER BY starts_at_epoch_millis DESC").use { result ->
                buildList { while (result.next()) add(result.getString("id")) }
            }
        }
        ids.mapNotNull { campaignById(connection, it) }
    }

    fun submitCampaign(adminUserId: String, campaignId: String): Campaign =
        changeCampaignStatus(adminUserId, campaignId, setOf(CampaignStatus.DRAFT, CampaignStatus.REJECTED), CampaignStatus.PENDING_REVIEW, true)

    fun approveCampaign(adminUserId: String, campaignId: String): Campaign =
        changeCampaignStatus(adminUserId, campaignId, setOf(CampaignStatus.PENDING_REVIEW), CampaignStatus.ACTIVE, false)

    fun rejectCampaign(adminUserId: String, campaignId: String): Campaign =
        changeCampaignStatus(adminUserId, campaignId, setOf(CampaignStatus.PENDING_REVIEW), CampaignStatus.REJECTED, false)

    private fun changeCampaignStatus(
        adminUserId: String,
        campaignId: String,
        allowedCurrentStatuses: Set<CampaignStatus>,
        newStatus: CampaignStatus,
        setSubmittedAt: Boolean
    ): Campaign = DatabaseFactory.transaction { connection ->
        ensureAdmin(connection, adminUserId)
        val current = connection.prepareStatement("SELECT status FROM campaigns WHERE id = ? FOR UPDATE").use { statement ->
            statement.setString(1, campaignId)
            statement.executeQuery().use { result ->
                if (!result.next()) throw ApiException(404, "Campaign not found")
                CampaignStatus.valueOf(result.getString("status"))
            }
        }
        if (current !in allowedCurrentStatuses) {
            throw ApiException(409, "Campaign cannot transition from $current to $newStatus")
        }
        val timestamp = now()
        val sql = if (setSubmittedAt) {
            "UPDATE campaigns SET status = ?, submitted_at_epoch_millis = ?, approved_at_epoch_millis = NULL WHERE id = ?"
        } else if (newStatus == CampaignStatus.ACTIVE) {
            "UPDATE campaigns SET status = ?, approved_at_epoch_millis = ? WHERE id = ?"
        } else {
            "UPDATE campaigns SET status = ? WHERE id = ?"
        }
        connection.prepareStatement(sql).use { statement ->
            statement.setString(1, newStatus.name)
            if (setSubmittedAt || newStatus == CampaignStatus.ACTIVE) {
                statement.setLong(2, timestamp)
                statement.setString(3, campaignId)
            } else {
                statement.setString(2, campaignId)
            }
            statement.executeUpdate()
        }
        campaignById(connection, campaignId) ?: error("Updated campaign could not be loaded")
    }

    fun addCampaignUpdate(adminUserId: String, campaignId: String, title: String, description: String): Campaign =
        DatabaseFactory.transaction { connection ->
            ensureAdmin(connection, adminUserId)
            val exists = connection.prepareStatement("SELECT id FROM campaigns WHERE id = ? FOR UPDATE").use { statement ->
                statement.setString(1, campaignId)
                statement.executeQuery().use { it.next() }
            }
            if (!exists) throw ApiException(404, "Campaign not found")
            val normalizedTitle = title.trim()
            val normalizedDescription = description.trim()
            if (normalizedTitle.isBlank() || normalizedTitle.length > 120) throw ApiException(400, "Update title must contain 1 to 120 characters")
            if (normalizedDescription.isBlank() || normalizedDescription.length > 5000) throw ApiException(400, "Update description must contain 1 to 5000 characters")
            connection.prepareStatement(
                "INSERT INTO campaign_updates (id, campaign_id, title, description, posted_at_epoch_millis) VALUES (?, ?, ?, ?, ?)"
            ).use { statement ->
                statement.setString(1, newId())
                statement.setString(2, campaignId)
                statement.setString(3, normalizedTitle)
                statement.setString(4, normalizedDescription)
                statement.setLong(5, now())
                statement.executeUpdate()
            }
            campaignById(connection, campaignId) ?: error("Updated campaign could not be loaded")
        }

    private fun ensureAdmin(connection: Connection, adminUserId: String) {
        val isAdmin = connection.prepareStatement("SELECT is_admin FROM users WHERE id = ?").use { statement ->
            statement.setString(1, adminUserId)
            statement.executeQuery().use { result -> result.next() && result.getBoolean("is_admin") }
        }
        if (!isAdmin) throw ApiException(403, "Administrator access required")
    }

    private fun validateCampaignInput(campaign: Campaign) {
        if (campaign.title.isBlank() || campaign.title.length > 160) throw ApiException(400, "Campaign title must contain 1 to 160 characters")
        if (campaign.description.isBlank() || campaign.description.length > 10000) throw ApiException(400, "Campaign description must contain 1 to 10000 characters")
        if (campaign.location.isBlank() || campaign.location.length > 160) throw ApiException(400, "Campaign location must contain 1 to 160 characters")
        if (campaign.organizer.name.isBlank() || campaign.organizer.name.length > 160) throw ApiException(400, "Organizer name must contain 1 to 160 characters")
        if (campaign.pricePerTree < 0L || campaign.pointsPerTree < 0 || campaign.targetTreeCount <= 0) throw ApiException(400, "Campaign price, points, and target are invalid")
        if (campaign.endsAtEpochMillis <= campaign.startsAtEpochMillis) throw ApiException(400, "Campaign end time must be after its start time")
        campaign.species.forEach {
            if (it.name.isBlank() || it.scientificName.isBlank()) throw ApiException(400, "Tree species name and scientific name are required")
            if (it.co2KgPerYear < 0.0 || it.growthMinMetersPerYear < 0.0 || it.growthMaxMetersPerYear < it.growthMinMetersPerYear) {
                throw ApiException(400, "Tree species measurements are invalid")
            }
        }
    }

    private fun upsertOrganizer(connection: Connection, organizer: Organizer) {
        connection.prepareStatement(
            """INSERT INTO organizers (id, name, is_verified, instagram_url, focus_area) VALUES (?, ?, ?, ?, ?)
               ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, is_verified = EXCLUDED.is_verified,
               instagram_url = EXCLUDED.instagram_url, focus_area = EXCLUDED.focus_area""".trimIndent()
        ).use { statement ->
            statement.setString(1, organizer.id)
            statement.setString(2, organizer.name.trim())
            statement.setBoolean(3, organizer.isVerified)
            statement.setString(4, organizer.instagramUrl)
            statement.setString(5, organizer.focusArea)
            statement.executeUpdate()
        }
    }

    private fun replaceCampaignSpecies(connection: Connection, campaignId: String, species: List<TreeSpecies>) {
        connection.prepareStatement("DELETE FROM campaign_species WHERE campaign_id = ?").use { statement ->
            statement.setString(1, campaignId)
            statement.executeUpdate()
        }
        species.forEachIndexed { index, treeSpecies ->
            connection.prepareStatement(
                """INSERT INTO tree_species (id, name, scientific_name, description, co2_kg_per_year, growth_min_meters_per_year, growth_max_meters_per_year)
                   VALUES (?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, scientific_name = EXCLUDED.scientific_name,
                   description = EXCLUDED.description, co2_kg_per_year = EXCLUDED.co2_kg_per_year,
                   growth_min_meters_per_year = EXCLUDED.growth_min_meters_per_year,
                   growth_max_meters_per_year = EXCLUDED.growth_max_meters_per_year""".trimIndent()
            ).use { statement ->
                statement.setString(1, treeSpecies.id)
                statement.setString(2, treeSpecies.name.trim())
                statement.setString(3, treeSpecies.scientificName.trim())
                statement.setString(4, treeSpecies.description.trim())
                statement.setDouble(5, treeSpecies.co2KgPerYear)
                statement.setDouble(6, treeSpecies.growthMinMetersPerYear)
                statement.setDouble(7, treeSpecies.growthMaxMetersPerYear)
                statement.executeUpdate()
            }
            connection.prepareStatement(
                "INSERT INTO campaign_species (campaign_id, species_id, display_order) VALUES (?, ?, ?)"
            ).use { statement ->
                statement.setString(1, campaignId)
                statement.setString(2, treeSpecies.id)
                statement.setInt(3, index)
                statement.executeUpdate()
            }
        }
    }

    private fun replaceCampaignUpdates(connection: Connection, campaignId: String, updates: List<CampaignUpdate>) {
        connection.prepareStatement("DELETE FROM campaign_updates WHERE campaign_id = ?").use { statement ->
            statement.setString(1, campaignId)
            statement.executeUpdate()
        }
        updates.forEach { update ->
            val title = update.title.trim()
            val description = update.description.trim()
            if (title.isNotBlank() && description.isNotBlank()) {
                connection.prepareStatement(
                    "INSERT INTO campaign_updates (id, campaign_id, title, description, posted_at_epoch_millis) VALUES (?, ?, ?, ?, ?)"
                ).use { statement ->
                    statement.setString(1, update.id.trim().ifBlank { newId() })
                    statement.setString(2, campaignId)
                    statement.setString(3, title)
                    statement.setString(4, description)
                    statement.setLong(5, update.postedAtEpochMillis.takeIf { it > 0L } ?: now())
                    statement.executeUpdate()
                }
            }
        }
    }

    private fun campaignById(connection: Connection, campaignId: String): Campaign? {
        val base = connection.prepareStatement(
            """SELECT c.*, o.name AS organizer_name, o.is_verified AS organizer_is_verified,
                      o.instagram_url AS organizer_instagram_url, o.focus_area AS organizer_focus_area
               FROM campaigns c JOIN organizers o ON o.id = c.organizer_id WHERE c.id = ?""".trimIndent()
        ).use { statement ->
            statement.setString(1, campaignId)
            statement.executeQuery().use { result ->
                if (!result.next()) return null
                Campaign(
                    id = result.getString("id"),
                    title = result.getString("title"),
                    description = result.getString("description"),
                    location = result.getString("location"),
                    category = CampaignCategory.valueOf(result.getString("category")),
                    imageUrl = result.getString("image_url"),
                    organizer = Organizer(
                        id = result.getString("organizer_id"),
                        name = result.getString("organizer_name"),
                        isVerified = result.getBoolean("organizer_is_verified"),
                        instagramUrl = result.getString("organizer_instagram_url"),
                        focusArea = result.getString("organizer_focus_area")
                    ),
                    isLandVerified = result.getBoolean("is_land_verified"),
                    species = emptyList(),
                    pricePerTree = result.getLong("price_per_tree"),
                    pointsPerTree = result.getInt("points_per_tree"),
                    targetTreeCount = result.getInt("target_tree_count"),
                    fundedTreeCount = result.getInt("funded_tree_count"),
                    reservedTreeCount = result.getInt("reserved_tree_count"),
                    plantedTreeCount = result.getInt("planted_tree_count"),
                    status = CampaignStatus.valueOf(result.getString("status")),
                    submittedAtEpochMillis = result.longOrNull("submitted_at_epoch_millis"),
                    approvedAtEpochMillis = result.longOrNull("approved_at_epoch_millis"),
                    startsAtEpochMillis = result.getLong("starts_at_epoch_millis"),
                    endsAtEpochMillis = result.getLong("ends_at_epoch_millis")
                )
            }
        } ?: return null
        return base.copy(
            species = campaignSpecies(connection, campaignId),
            updates = campaignUpdates(connection, campaignId)
        )
    }

    private fun campaignSpecies(connection: Connection, campaignId: String): List<TreeSpecies> =
        connection.prepareStatement(
            """SELECT s.* FROM tree_species s JOIN campaign_species cs ON cs.species_id = s.id
               WHERE cs.campaign_id = ? ORDER BY cs.display_order""".trimIndent()
        ).use { statement ->
            statement.setString(1, campaignId)
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) add(
                        TreeSpecies(
                            id = result.getString("id"),
                            name = result.getString("name"),
                            scientificName = result.getString("scientific_name"),
                            description = result.getString("description"),
                            co2KgPerYear = result.getDouble("co2_kg_per_year"),
                            growthMinMetersPerYear = result.getDouble("growth_min_meters_per_year"),
                            growthMaxMetersPerYear = result.getDouble("growth_max_meters_per_year")
                        )
                    )
                }
            }
        }

    private fun campaignUpdates(connection: Connection, campaignId: String): List<CampaignUpdate> =
        connection.prepareStatement(
            "SELECT * FROM campaign_updates WHERE campaign_id = ? ORDER BY posted_at_epoch_millis DESC"
        ).use { statement ->
            statement.setString(1, campaignId)
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) add(
                        CampaignUpdate(
                            id = result.getString("id"),
                            title = result.getString("title"),
                            description = result.getString("description"),
                            postedAtEpochMillis = result.getLong("posted_at_epoch_millis")
                        )
                    )
                }
            }
        }

    fun createDonation(userId: String, request: CreateDonationRequest): CreatedDonation =
        DatabaseFactory.transaction { connection ->
            RequestValidation.validateTreeCount(request.treeCount)
            connection.prepareStatement("SELECT id FROM campaigns WHERE id = ? FOR UPDATE").use { statement ->
                statement.setString(1, request.campaignId)
                statement.executeQuery().use { result ->
                    if (!result.next()) throw ApiException(404, "Campaign not found")
                }
            }

            val createdAt = now()
            expirePendingPaymentsForCampaign(connection, request.campaignId, createdAt)
            val campaign = campaignById(connection, request.campaignId)
                ?: throw ApiException(404, "Campaign not found")
            if (campaign.status != CampaignStatus.ACTIVE) {
                throw ApiException(409, "Campaign is not accepting donations")
            }
            if (createdAt < campaign.startsAtEpochMillis || createdAt > campaign.endsAtEpochMillis) {
                throw ApiException(409, "Campaign is outside its donation period")
            }
            if (campaign.pricePerTree <= 0L) throw ApiException(409, "Campaign price is not configured")
            val availableTreeCount = campaign.targetTreeCount.toLong() - campaign.fundedTreeCount.toLong() - campaign.reservedTreeCount.toLong()
            if (request.treeCount.toLong() > availableTreeCount) {
                throw ApiException(409, "Requested tree count exceeds the campaign's remaining available target")
            }

            val total = try {
                Math.multiplyExact(campaign.pricePerTree, request.treeCount.toLong())
            } catch (_: ArithmeticException) {
                throw ApiException(400, "Donation amount is too large")
            }
            val fee = total / 10L
            val plantingShare = total - fee
            val averageCo2 = campaign.species.map { it.co2KgPerYear }.average().takeUnless { it.isNaN() || it.isInfinite() } ?: 0.0
            val points = try {
                Math.multiplyExact(campaign.pointsPerTree, request.treeCount)
            } catch (_: ArithmeticException) {
                throw ApiException(400, "Leaf Points amount is too large")
            }
            val co2Impact = try {
                java.math.BigDecimal.valueOf(averageCo2)
                    .multiply(java.math.BigDecimal.valueOf(request.treeCount.toLong()))
                    .setScale(0, java.math.RoundingMode.HALF_UP)
                    .longValueExact()
            } catch (_: ArithmeticException) {
                throw ApiException(400, "Estimated environmental impact is too large")
            }

            val reservationUpdated = connection.prepareStatement(
                """UPDATE campaigns SET reserved_tree_count = reserved_tree_count + ?
                   WHERE id = ? AND funded_tree_count + reserved_tree_count + ? <= target_tree_count""".trimIndent()
            ).use { statement ->
                statement.setInt(1, request.treeCount)
                statement.setString(2, campaign.id)
                statement.setInt(3, request.treeCount)
                statement.executeUpdate()
            }
            if (reservationUpdated != 1) throw ApiException(409, "Campaign no longer has enough trees available")

            val donation = Donation(
                id = newId(), donorUserId = userId, campaignId = campaign.id,
                treeCount = request.treeCount, pricePerTree = campaign.pricePerTree,
                totalAmount = total, treePlantingShare = plantingShare, platformFeeShare = fee,
                leafPointsEarned = points, co2ImpactKgPerYear = co2Impact,
                status = DonationStatus.PENDING_PAYMENT, createdAtEpochMillis = createdAt
            )
            val payment = Payment(
                id = newId(), donationId = donation.id, amount = total, method = request.paymentMethod,
                status = PaymentStatus.PENDING, createdAtEpochMillis = createdAt,
                expiresAtEpochMillis = Math.addExact(createdAt, PAYMENT_EXPIRY_MILLIS)
            )

            connection.prepareStatement(
                """INSERT INTO donations (id, donor_user_id, campaign_id, tree_count, price_per_tree, total_amount,
                   tree_planting_share, platform_fee_share, leaf_points_earned, co2_impact_kg_per_year, status,
                   created_at_epoch_millis) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""".trimIndent()
            ).use { statement ->
                statement.setString(1, donation.id)
                statement.setString(2, donation.donorUserId)
                statement.setString(3, donation.campaignId)
                statement.setInt(4, donation.treeCount)
                statement.setLong(5, donation.pricePerTree)
                statement.setLong(6, donation.totalAmount)
                statement.setLong(7, donation.treePlantingShare)
                statement.setLong(8, donation.platformFeeShare)
                statement.setInt(9, donation.leafPointsEarned)
                statement.setLong(10, donation.co2ImpactKgPerYear)
                statement.setString(11, donation.status.name)
                statement.setLong(12, donation.createdAtEpochMillis)
                statement.executeUpdate()
            }
            connection.prepareStatement(
                """INSERT INTO payments (id, donation_id, amount, method, status, created_at_epoch_millis, expires_at_epoch_millis)
                   VALUES (?, ?, ?, ?, ?, ?, ?)""".trimIndent()
            ).use { statement ->
                statement.setString(1, payment.id)
                statement.setString(2, payment.donationId)
                statement.setLong(3, payment.amount)
                statement.setString(4, payment.method.name)
                statement.setString(5, payment.status.name)
                statement.setLong(6, payment.createdAtEpochMillis)
                statement.setNullableLong(7, payment.expiresAtEpochMillis)
                statement.executeUpdate()
            }
            CreatedDonation(donation, payment)
        }

    fun listDonations(userId: String): List<Donation> = DatabaseFactory.read { connection ->
        connection.prepareStatement("SELECT * FROM donations WHERE donor_user_id = ? ORDER BY created_at_epoch_millis DESC").use { statement ->
            statement.setString(1, userId)
            statement.executeQuery().use { result -> buildList { while (result.next()) add(donation(result)) } }
        }
    }

    fun getDonation(userId: String, donationId: String): Donation? = DatabaseFactory.read { connection ->
        connection.prepareStatement("SELECT * FROM donations WHERE id = ? AND donor_user_id = ?").use { statement ->
            statement.setString(1, donationId)
            statement.setString(2, userId)
            statement.executeQuery().use { result -> if (result.next()) donation(result) else null }
        }
    }

    fun getPayment(userId: String, paymentId: String): PaymentWithDonation? = DatabaseFactory.read { connection ->
        paymentWithDonation(connection, userId, paymentId)
    }

    fun getPaymentForDonation(userId: String, donationId: String): PaymentWithDonation? = DatabaseFactory.read { connection ->
        connection.prepareStatement("SELECT id FROM payments WHERE donation_id = ?").use { statement ->
            statement.setString(1, donationId)
            statement.executeQuery().use { result ->
                if (!result.next()) return@read null
                paymentWithDonation(connection, userId, result.getString("id"))
            }
        }
    }

    private fun paymentWithDonationById(connection: Connection, paymentId: String): PaymentWithDonation? {
        val storedPayment = connection.prepareStatement("SELECT * FROM payments WHERE id = ?").use { statement ->
            statement.setString(1, paymentId)
            statement.executeQuery().use { result -> if (result.next()) payment(result) else null }
        } ?: return null
        val storedDonation = connection.prepareStatement("SELECT * FROM donations WHERE id = ?").use { statement ->
            statement.setString(1, storedPayment.donationId)
            statement.executeQuery().use { result -> if (result.next()) donation(result) else null }
        } ?: return null
        return PaymentWithDonation(storedPayment, storedDonation)
    }

    private fun paymentWithDonationByIdForUpdate(connection: Connection, paymentId: String): PaymentWithDonation? {
        val row = connection.prepareStatement(
            "SELECT p.* FROM payments p JOIN donations d ON d.id = p.donation_id WHERE p.id = ? FOR UPDATE OF p, d"
        ).use { statement ->
            statement.setString(1, paymentId)
            statement.executeQuery().use { result -> if (result.next()) payment(result) else null }
        } ?: return null
        val donation = connection.prepareStatement("SELECT * FROM donations WHERE id = ?").use { statement ->
            statement.setString(1, row.donationId)
            statement.executeQuery().use { result -> if (result.next()) donation(result) else null }
        } ?: return null
        return PaymentWithDonation(row, donation)
    }

    private fun paymentWithDonation(connection: Connection, userId: String, paymentId: String): PaymentWithDonation? {
        val storedPayment = connection.prepareStatement(
            """SELECT p.* FROM payments p JOIN donations d ON d.id = p.donation_id
               WHERE p.id = ? AND d.donor_user_id = ?""".trimIndent()
        ).use { statement ->
            statement.setString(1, paymentId)
            statement.setString(2, userId)
            statement.executeQuery().use { result -> if (result.next()) payment(result) else null }
        } ?: return null
        val storedDonation = connection.prepareStatement(
            "SELECT * FROM donations WHERE id = ? AND donor_user_id = ?"
        ).use { statement ->
            statement.setString(1, storedPayment.donationId)
            statement.setString(2, userId)
            statement.executeQuery().use { result -> if (result.next()) donation(result) else null }
        } ?: return null
        return PaymentWithDonation(storedPayment, storedDonation)
    }

    fun listPendingPaymentReviews(): List<PendingPaymentReview> {
        expireOverduePayments()
        return DatabaseFactory.read { connection ->
            val pendingRows = connection.prepareStatement(
                """SELECT p.id AS payment_id, u.email AS donor_email, u.display_name AS donor_display_name,
                          c.title AS campaign_title
                   FROM payments p
                   JOIN donations d ON d.id = p.donation_id
                   JOIN users u ON u.id = d.donor_user_id
                   JOIN campaigns c ON c.id = d.campaign_id
                   WHERE p.status = 'PENDING' AND d.status = 'PENDING_PAYMENT'
                   ORDER BY p.created_at_epoch_millis ASC""".trimIndent()
            ).use { statement ->
                statement.executeQuery().use { result ->
                    buildList {
                        while (result.next()) {
                            add(
                                PendingPaymentRow(
                                    result.getString("payment_id"),
                                    result.getString("donor_email"),
                                    result.getString("donor_display_name"),
                                    result.getString("campaign_title")
                                )
                            )
                        }
                    }
                }
            }
            pendingRows.mapNotNull { row ->
                val details = paymentWithDonationById(connection, row.paymentId) ?: return@mapNotNull null
                PendingPaymentReview(details, row.donorEmail, row.donorDisplayName, row.campaignTitle)
            }
        }
    }

    fun reviewPaymentAsAdmin(
        paymentId: String,
        adminUserId: String,
        approve: Boolean,
        note: String?
    ): PaymentReviewResult = DatabaseFactory.transaction { connection ->
        val admin = findUserById(connection, adminUserId)
            ?: throw ApiException(401, "Admin account not found")
        if (!admin.isAdmin) throw ApiException(403, "Administrator access required")

        val campaignId = connection.prepareStatement(
            "SELECT d.campaign_id FROM payments p JOIN donations d ON d.id = p.donation_id WHERE p.id = ?"
        ).use { statement ->
            statement.setString(1, paymentId)
            statement.executeQuery().use { result ->
                if (!result.next()) throw ApiException(404, "Payment not found")
                result.getString("campaign_id")
            }
        }

        connection.prepareStatement("SELECT id FROM campaigns WHERE id = ? FOR UPDATE").use { statement ->
            statement.setString(1, campaignId)
            statement.executeQuery().use { result ->
                if (!result.next()) throw ApiException(404, "Campaign not found")
            }
        }

        val reviewedAt = now()
        val current = paymentWithDonationByIdForUpdate(connection, paymentId)
            ?: throw ApiException(404, "Payment not found")

        if (approve && current.payment.status == PaymentStatus.PAID) {
            return@transaction PaymentReviewResult(current, false)
        }
        if (!approve && current.payment.status == PaymentStatus.FAILED) {
            return@transaction PaymentReviewResult(current, false)
        }
        if (current.payment.status != PaymentStatus.PENDING || current.donation.status != DonationStatus.PENDING_PAYMENT) {
            throw ApiException(409, "This payment is no longer pending and cannot be reviewed")
        }
        if (current.payment.expiresAtEpochMillis != null && current.payment.expiresAtEpochMillis <= reviewedAt) {
            expireSinglePayment(connection, current.payment.id, current.donation.id, current.donation.campaignId, current.donation.treeCount, reviewedAt)
            val expired = paymentWithDonationById(connection, paymentId) ?: error("Expired payment could not be reloaded")
            return@transaction PaymentReviewResult(expired, true)
        }

        if (approve) {
            val campaignUpdated = connection.prepareStatement(
                """UPDATE campaigns
                   SET reserved_tree_count = reserved_tree_count - ?,
                       funded_tree_count = funded_tree_count + ?,
                       status = CASE
                           WHEN funded_tree_count + ? >= target_tree_count AND reserved_tree_count - ? = 0 THEN 'COMPLETED'
                           ELSE status
                       END
                   WHERE id = ? AND reserved_tree_count >= ?
                     AND funded_tree_count + ? <= target_tree_count""".trimIndent()
            ).use { statement ->
                statement.setInt(1, current.donation.treeCount)
                statement.setInt(2, current.donation.treeCount)
                statement.setInt(3, current.donation.treeCount)
                statement.setInt(4, current.donation.treeCount)
                statement.setString(5, campaignId)
                statement.setInt(6, current.donation.treeCount)
                statement.setInt(7, current.donation.treeCount)
                statement.executeUpdate()
            }
            if (campaignUpdated != 1) {
                throw ApiException(409, "The campaign reservation could not be fulfilled; payment requires manual resolution")
            }

            connection.prepareStatement(
                """UPDATE payments SET status = 'PAID', paid_at_epoch_millis = ?, provider_name = 'ADMIN_MANUAL',
                   reviewed_by_user_id = ?, reviewed_at_epoch_millis = ?, review_note = ?
                   WHERE id = ? AND status = 'PENDING'""".trimIndent()
            ).use { statement ->
                statement.setLong(1, reviewedAt)
                statement.setString(2, adminUserId)
                statement.setLong(3, reviewedAt)
                statement.setString(4, note)
                statement.setString(5, paymentId)
                if (statement.executeUpdate() != 1) throw ApiException(409, "Payment has already been reviewed")
            }
            connection.prepareStatement(
                "UPDATE donations SET status = 'PAID', paid_at_epoch_millis = ? WHERE id = ? AND status = 'PENDING_PAYMENT'"
            ).use { statement ->
                statement.setLong(1, reviewedAt)
                statement.setString(2, current.donation.id)
                if (statement.executeUpdate() != 1) throw ApiException(409, "Donation has already been reviewed")
            }
            connection.prepareStatement(
                """UPDATE users SET leaf_points_balance = leaf_points_balance + ?,
                   total_trees_funded = total_trees_funded + ?, total_donated_amount = total_donated_amount + ?,
                   updated_at_epoch_millis = ? WHERE id = ?""".trimIndent()
            ).use { statement ->
                statement.setInt(1, current.donation.leafPointsEarned)
                statement.setInt(2, current.donation.treeCount)
                statement.setLong(3, current.donation.totalAmount)
                statement.setLong(4, reviewedAt)
                statement.setString(5, current.donation.donorUserId)
                if (statement.executeUpdate() != 1) throw ApiException(404, "Donor account not found")
            }

            if (current.donation.leafPointsEarned > 0) {
                connection.prepareStatement(
                    """INSERT INTO leaf_point_transactions (id, user_id, points_change, type, description, donation_id, created_at_epoch_millis)
                       VALUES (?, ?, ?, 'EARNED', ?, ?, ?)""".trimIndent()
                ).use { statement ->
                    statement.setString(1, newId())
                    statement.setString(2, current.donation.donorUserId)
                    statement.setInt(3, current.donation.leafPointsEarned)
                    statement.setString(4, "Earned from donation ${current.donation.id}")
                    statement.setString(5, current.donation.id)
                    statement.setLong(6, reviewedAt)
                    statement.executeUpdate()
                }
            }

            val speciesNames = campaignSpecies(connection, campaignId).map { it.name }.ifEmpty { listOf("Unspecified") }
            connection.prepareStatement(
                """INSERT INTO funded_trees (id, donation_id, campaign_id, owner_user_id, tree_type, status, last_updated_at_epoch_millis)
                   VALUES (?, ?, ?, ?, ?, 'PLANNED', ?)""".trimIndent()
            ).use { statement ->
                repeat(current.donation.treeCount) { index ->
                    statement.setString(1, newId())
                    statement.setString(2, current.donation.id)
                    statement.setString(3, campaignId)
                    statement.setString(4, current.donation.donorUserId)
                    statement.setString(5, speciesNames[index % speciesNames.size])
                    statement.setLong(6, reviewedAt)
                    statement.addBatch()
                }
                statement.executeBatch()
            }
        } else {
            connection.prepareStatement(
                """UPDATE payments SET status = 'FAILED', provider_name = 'ADMIN_MANUAL',
                   reviewed_by_user_id = ?, reviewed_at_epoch_millis = ?, review_note = ?
                   WHERE id = ? AND status = 'PENDING'""".trimIndent()
            ).use { statement ->
                statement.setString(1, adminUserId)
                statement.setLong(2, reviewedAt)
                statement.setString(3, note)
                statement.setString(4, paymentId)
                if (statement.executeUpdate() != 1) throw ApiException(409, "Payment has already been reviewed")
            }
            connection.prepareStatement(
                "UPDATE donations SET status = 'FAILED' WHERE id = ? AND status = 'PENDING_PAYMENT'"
            ).use { statement ->
                statement.setString(1, current.donation.id)
                if (statement.executeUpdate() != 1) throw ApiException(409, "Donation has already been reviewed")
            }
            connection.prepareStatement(
                "UPDATE campaigns SET reserved_tree_count = reserved_tree_count - ? WHERE id = ? AND reserved_tree_count >= ?"
            ).use { statement ->
                statement.setInt(1, current.donation.treeCount)
                statement.setString(2, campaignId)
                statement.setInt(3, current.donation.treeCount)
                if (statement.executeUpdate() != 1) throw ApiException(409, "Campaign reservation could not be released")
            }
        }

        val updated = paymentWithDonationById(connection, paymentId)
            ?: error("Reviewed payment could not be reloaded")
        PaymentReviewResult(updated, true)
    }

    fun expireOverduePayments() {
        val currentTime = now()
        val campaignIds = DatabaseFactory.read { connection ->
            connection.prepareStatement(
                """SELECT DISTINCT d.campaign_id FROM payments p
                   JOIN donations d ON d.id = p.donation_id
                   WHERE p.status = 'PENDING' AND p.expires_at_epoch_millis <= ?""".trimIndent()
            ).use { statement ->
                statement.setLong(1, currentTime)
                statement.executeQuery().use { result -> buildList { while (result.next()) add(result.getString("campaign_id")) } }
            }
        }
        campaignIds.forEach { campaignId ->
            DatabaseFactory.transaction { connection ->
                connection.prepareStatement("SELECT id FROM campaigns WHERE id = ? FOR UPDATE").use { statement ->
                    statement.setString(1, campaignId)
                    statement.executeQuery().use { it.next() }
                }
                expirePendingPaymentsForCampaign(connection, campaignId, currentTime)
            }
        }
    }

    private fun expirePendingPaymentsForCampaign(connection: Connection, campaignId: String, currentTime: Long) {
        val overdue = connection.prepareStatement(
            """SELECT p.id AS payment_id, d.id AS donation_id, d.tree_count
               FROM payments p JOIN donations d ON d.id = p.donation_id
               WHERE d.campaign_id = ? AND p.status = 'PENDING'
                 AND p.expires_at_epoch_millis IS NOT NULL AND p.expires_at_epoch_millis <= ?
               ORDER BY p.id FOR UPDATE OF p, d""".trimIndent()
        ).use { statement ->
            statement.setString(1, campaignId)
            statement.setLong(2, currentTime)
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) add(Triple(result.getString("payment_id"), result.getString("donation_id"), result.getInt("tree_count")))
                }
            }
        }
        overdue.forEach { (paymentId, donationId, treeCount) ->
            expireSinglePayment(connection, paymentId, donationId, campaignId, treeCount, currentTime)
        }
        connection.prepareStatement(
            "UPDATE campaigns SET status = 'COMPLETED' WHERE id = ? AND status = 'ACTIVE' AND funded_tree_count >= target_tree_count AND reserved_tree_count = 0"
        ).use { statement ->
            statement.setString(1, campaignId)
            statement.executeUpdate()
        }
    }

    private fun expireSinglePayment(
        connection: Connection,
        paymentId: String,
        donationId: String,
        campaignId: String,
        treeCount: Int,
        expiredAt: Long
    ) {
        val paymentUpdated = connection.prepareStatement(
            "UPDATE payments SET status = 'EXPIRED', provider_name = 'SYSTEM', reviewed_at_epoch_millis = ? WHERE id = ? AND status = 'PENDING'"
        ).use { statement ->
            statement.setLong(1, expiredAt)
            statement.setString(2, paymentId)
            statement.executeUpdate()
        }
        if (paymentUpdated == 1) {
            connection.prepareStatement(
                "UPDATE donations SET status = 'FAILED' WHERE id = ? AND status = 'PENDING_PAYMENT'"
            ).use { statement ->
                statement.setString(1, donationId)
                statement.executeUpdate()
            }
            connection.prepareStatement(
                "UPDATE campaigns SET reserved_tree_count = GREATEST(reserved_tree_count - ?, 0) WHERE id = ?"
            ).use { statement ->
                statement.setInt(1, treeCount)
                statement.setString(2, campaignId)
                statement.executeUpdate()
            }
        }
    }

    fun treesForUser(userId: String): List<FundedTree> = DatabaseFactory.read { connection ->
        connection.prepareStatement("SELECT * FROM funded_trees WHERE owner_user_id = ? ORDER BY last_updated_at_epoch_millis DESC NULLS LAST").use { statement ->
            statement.setString(1, userId)
            statement.executeQuery().use { result -> buildList { while (result.next()) add(fundedTree(result)) } }
        }
    }

    fun treeUpdates(userId: String, treeId: String): List<TreeUpdate> = DatabaseFactory.read { connection ->
        connection.prepareStatement(
            """SELECT tu.* FROM tree_updates tu JOIN funded_trees ft ON ft.id = tu.tree_id
               WHERE tu.tree_id = ? AND ft.owner_user_id = ? ORDER BY tu.recorded_at_epoch_millis DESC""".trimIndent()
        ).use { statement ->
            statement.setString(1, treeId)
            statement.setString(2, userId)
            statement.executeQuery().use { result -> buildList { while (result.next()) add(treeUpdate(result)) } }
        }
    }

    fun pointTransactions(userId: String): List<LeafPointTransaction> = DatabaseFactory.read { connection ->
        connection.prepareStatement("SELECT * FROM leaf_point_transactions WHERE user_id = ? ORDER BY created_at_epoch_millis DESC").use { statement ->
            statement.setString(1, userId)
            statement.executeQuery().use { result -> buildList { while (result.next()) add(pointTransaction(result)) } }
        }
    }

    fun pointBalance(userId: String): Int = DatabaseFactory.read { connection ->
        connection.prepareStatement("SELECT leaf_points_balance FROM users WHERE id = ?").use { statement ->
            statement.setString(1, userId)
            statement.executeQuery().use { result ->
                if (!result.next()) throw ApiException(404, "User profile not found")
                result.getInt("leaf_points_balance")
            }
        }
    }

    fun listRewards(): List<LeafReward> = DatabaseFactory.read { connection ->
        connection.prepareStatement("SELECT * FROM leaf_rewards WHERE is_active = TRUE ORDER BY cost_points, name").use { statement ->
            statement.executeQuery().use { result -> buildList { while (result.next()) add(reward(result)) } }
        }
    }

    fun redeemReward(userId: String, rewardId: String): RedeemRewardResponse =
        DatabaseFactory.transaction { connection ->
            val reward = connection.prepareStatement("SELECT * FROM leaf_rewards WHERE id = ? AND is_active = TRUE FOR UPDATE").use { statement ->
                statement.setString(1, rewardId)
                statement.executeQuery().use { result -> if (result.next()) reward(result) else null }
            } ?: throw ApiException(404, "Reward not found")

            val balance = connection.prepareStatement("SELECT leaf_points_balance FROM users WHERE id = ? FOR UPDATE").use { statement ->
                statement.setString(1, userId)
                statement.executeQuery().use { result ->
                    if (!result.next()) throw ApiException(404, "User profile not found")
                    result.getInt("leaf_points_balance")
                }
            }
            if (balance < reward.costPoints) throw ApiException(409, "Not enough Leaf Points")

            connection.prepareStatement("UPDATE users SET leaf_points_balance = leaf_points_balance - ?, updated_at_epoch_millis = ? WHERE id = ?").use { statement ->
                statement.setInt(1, reward.costPoints)
                statement.setLong(2, now())
                statement.setString(3, userId)
                statement.executeUpdate()
            }
            val transaction = LeafPointTransaction(
                id = newId(), userId = userId, pointsChange = -reward.costPoints,
                type = LeafPointTransactionType.REDEEMED, description = "Redeemed ${reward.name}",
                rewardId = reward.id, createdAtEpochMillis = now()
            )
            connection.prepareStatement(
                """INSERT INTO leaf_point_transactions (id, user_id, points_change, type, description, reward_id, created_at_epoch_millis)
                   VALUES (?, ?, ?, ?, ?, ?, ?)""".trimIndent()
            ).use { statement ->
                statement.setString(1, transaction.id)
                statement.setString(2, userId)
                statement.setInt(3, transaction.pointsChange)
                statement.setString(4, transaction.type.name)
                statement.setString(5, transaction.description)
                statement.setString(6, transaction.rewardId)
                statement.setLong(7, transaction.createdAtEpochMillis)
                statement.executeUpdate()
            }
            RedeemRewardResponse(reward, reward.costPoints, balance - reward.costPoints, transaction)
        }

    private fun storedUser(result: ResultSet): StoredUser {
        val consent = UserConsent(
            termsVersion = result.getString("terms_version"),
            termsAcceptedAtEpochMillis = result.longOrNull("terms_accepted_at_epoch_millis"),
            privacyPolicyVersion = result.getString("privacy_policy_version"),
            privacyPolicyAcceptedAtEpochMillis = result.longOrNull("privacy_policy_accepted_at_epoch_millis")
        )
        val profile = UserProfile(
            id = result.getString("id"),
            displayName = result.getString("display_name"),
            profileImageUri = result.getString("profile_image_uri"),
            leafPointsBalance = result.getInt("leaf_points_balance"),
            totalTreesFunded = result.getInt("total_trees_funded"),
            totalDonatedAmount = result.getLong("total_donated_amount"),
            consent = consent,
            isAdmin = result.getBoolean("is_admin")
        )
        return StoredUser(result.getString("id"), result.getString("email"), result.getString("password_hash"), profile, result.getBoolean("is_admin"))
    }

    private fun donation(result: ResultSet) = Donation(
        id = result.getString("id"), donorUserId = result.getString("donor_user_id"),
        campaignId = result.getString("campaign_id"), treeCount = result.getInt("tree_count"),
        pricePerTree = result.getLong("price_per_tree"), totalAmount = result.getLong("total_amount"),
        treePlantingShare = result.getLong("tree_planting_share"), platformFeeShare = result.getLong("platform_fee_share"),
        leafPointsEarned = result.getInt("leaf_points_earned"), co2ImpactKgPerYear = result.getLong("co2_impact_kg_per_year"),
        status = DonationStatus.valueOf(result.getString("status")),
        createdAtEpochMillis = result.getLong("created_at_epoch_millis"),
        paidAtEpochMillis = result.longOrNull("paid_at_epoch_millis")
    )

    private fun payment(result: ResultSet) = Payment(
        id = result.getString("id"), donationId = result.getString("donation_id"), amount = result.getLong("amount"),
        method = PaymentMethod.valueOf(result.getString("method")), status = PaymentStatus.valueOf(result.getString("status")),
        providerName = result.getString("provider_name"), providerTransactionId = result.getString("provider_transaction_id"),
        qrCodeUrl = result.getString("qr_code_url"), createdAtEpochMillis = result.getLong("created_at_epoch_millis"),
        expiresAtEpochMillis = result.longOrNull("expires_at_epoch_millis"), paidAtEpochMillis = result.longOrNull("paid_at_epoch_millis"),
        reviewedByUserId = result.getString("reviewed_by_user_id"),
        reviewedAtEpochMillis = result.longOrNull("reviewed_at_epoch_millis"),
        reviewNote = result.getString("review_note")
    )

    private fun fundedTree(result: ResultSet) = FundedTree(
        id = result.getString("id"), donationId = result.getString("donation_id"), campaignId = result.getString("campaign_id"),
        ownerUserId = result.getString("owner_user_id"), treeType = result.getString("tree_type"),
        status = TreeStatus.valueOf(result.getString("status")), plantedAtEpochMillis = result.longOrNull("planted_at_epoch_millis"),
        latitude = result.doubleOrNull("latitude"), longitude = result.doubleOrNull("longitude"),
        imageUrl = result.getString("image_url"), lastUpdatedAtEpochMillis = result.longOrNull("last_updated_at_epoch_millis")
    )

    private fun treeUpdate(result: ResultSet) = TreeUpdate(
        id = result.getString("id"), treeId = result.getString("tree_id"), status = TreeStatus.valueOf(result.getString("status")),
        message = result.getString("message"), recordedAtEpochMillis = result.getLong("recorded_at_epoch_millis"),
        imageUrl = result.getString("image_url"), latitude = result.doubleOrNull("latitude"), longitude = result.doubleOrNull("longitude")
    )

    private fun pointTransaction(result: ResultSet) = LeafPointTransaction(
        id = result.getString("id"), userId = result.getString("user_id"), pointsChange = result.getInt("points_change"),
        type = LeafPointTransactionType.valueOf(result.getString("type")), description = result.getString("description"),
        donationId = result.getString("donation_id"), rewardId = result.getString("reward_id"),
        expiresAtEpochMillis = result.longOrNull("expires_at_epoch_millis"), createdAtEpochMillis = result.getLong("created_at_epoch_millis")
    )

    private fun reward(result: ResultSet) = LeafReward(
        id = result.getString("id"), name = result.getString("name"), description = result.getString("description"),
        imageUrl = result.getString("image_url"), costPoints = result.getInt("cost_points"),
        type = LeafRewardType.valueOf(result.getString("type")), isLimited = result.getBoolean("is_limited")
    )

    private fun ResultSet.longOrNull(column: String): Long? {
        val value = getLong(column)
        return if (wasNull()) null else value
    }

    private fun ResultSet.doubleOrNull(column: String): Double? {
        val value = getDouble(column)
        return if (wasNull()) null else value
    }

    private fun java.sql.PreparedStatement.setNullableLong(index: Int, value: Long?) {
        if (value == null) setNull(index, java.sql.Types.BIGINT) else setLong(index, value)
    }

    private fun newId(): String = UUID.randomUUID().toString()
    private fun now(): Long = System.currentTimeMillis()

    private companion object {
        const val PAYMENT_EXPIRY_MILLIS = 30L * 60L * 1000L
    }
}
