CREATE TABLE IF NOT EXISTS users (
    id TEXT PRIMARY KEY,
    email TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    display_name TEXT NOT NULL,
    profile_image_uri TEXT,
    is_admin BOOLEAN NOT NULL DEFAULT FALSE,
    leaf_points_balance INTEGER NOT NULL DEFAULT 0 CHECK (leaf_points_balance >= 0),
    total_trees_funded INTEGER NOT NULL DEFAULT 0 CHECK (total_trees_funded >= 0),
    total_donated_amount BIGINT NOT NULL DEFAULT 0 CHECK (total_donated_amount >= 0),
    terms_version TEXT,
    terms_accepted_at_epoch_millis BIGINT,
    privacy_policy_version TEXT,
    privacy_policy_accepted_at_epoch_millis BIGINT,
    created_at_epoch_millis BIGINT NOT NULL,
    updated_at_epoch_millis BIGINT NOT NULL
);

ALTER TABLE users ADD COLUMN IF NOT EXISTS is_admin BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS organizers (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    is_verified BOOLEAN NOT NULL DEFAULT FALSE,
    instagram_url TEXT,
    focus_area TEXT
);

CREATE TABLE IF NOT EXISTS tree_species (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    scientific_name TEXT NOT NULL,
    description TEXT NOT NULL,
    co2_kg_per_year DOUBLE PRECISION NOT NULL,
    growth_min_meters_per_year DOUBLE PRECISION NOT NULL,
    growth_max_meters_per_year DOUBLE PRECISION NOT NULL
);

CREATE TABLE IF NOT EXISTS campaigns (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    description TEXT NOT NULL,
    location TEXT NOT NULL,
    category TEXT NOT NULL CHECK (category IN ('FOREST', 'COASTAL', 'URBAN')),
    image_url TEXT,
    organizer_id TEXT NOT NULL REFERENCES organizers(id),
    is_land_verified BOOLEAN NOT NULL DEFAULT FALSE,
    price_per_tree BIGINT NOT NULL CHECK (price_per_tree >= 0),
    points_per_tree INTEGER NOT NULL CHECK (points_per_tree >= 0),
    target_tree_count INTEGER NOT NULL CHECK (target_tree_count >= 0),
    funded_tree_count INTEGER NOT NULL DEFAULT 0 CHECK (funded_tree_count >= 0),
    reserved_tree_count INTEGER NOT NULL DEFAULT 0 CHECK (reserved_tree_count >= 0),
    planted_tree_count INTEGER NOT NULL DEFAULT 0 CHECK (planted_tree_count >= 0),
    status TEXT NOT NULL CHECK (status IN ('DRAFT', 'PENDING_REVIEW', 'ACTIVE', 'PAUSED', 'COMPLETED', 'REJECTED')),
    submitted_at_epoch_millis BIGINT,
    approved_at_epoch_millis BIGINT,
    starts_at_epoch_millis BIGINT NOT NULL,
    ends_at_epoch_millis BIGINT NOT NULL
);

ALTER TABLE campaigns ADD COLUMN IF NOT EXISTS reserved_tree_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE campaigns DROP CONSTRAINT IF EXISTS campaigns_category_check;
ALTER TABLE campaigns ADD CONSTRAINT campaigns_category_check CHECK (category IN ('FOREST', 'COASTAL', 'URBAN'));

CREATE TABLE IF NOT EXISTS campaign_species (
    campaign_id TEXT NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    species_id TEXT NOT NULL REFERENCES tree_species(id),
    display_order INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (campaign_id, species_id)
);

CREATE TABLE IF NOT EXISTS campaign_updates (
    id TEXT PRIMARY KEY,
    campaign_id TEXT NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    description TEXT NOT NULL,
    posted_at_epoch_millis BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS donations (
    id TEXT PRIMARY KEY,
    donor_user_id TEXT NOT NULL REFERENCES users(id),
    campaign_id TEXT NOT NULL REFERENCES campaigns(id),
    tree_count INTEGER NOT NULL CHECK (tree_count > 0),
    price_per_tree BIGINT NOT NULL,
    total_amount BIGINT NOT NULL,
    tree_planting_share BIGINT NOT NULL,
    platform_fee_share BIGINT NOT NULL,
    leaf_points_earned INTEGER NOT NULL,
    co2_impact_kg_per_year BIGINT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'CANCELLED', 'FAILED')),
    created_at_epoch_millis BIGINT NOT NULL,
    paid_at_epoch_millis BIGINT
);

CREATE TABLE IF NOT EXISTS payments (
    id TEXT PRIMARY KEY,
    donation_id TEXT NOT NULL UNIQUE REFERENCES donations(id),
    amount BIGINT NOT NULL,
    method TEXT NOT NULL CHECK (method IN ('QRIS', 'E_WALLET', 'BANK_TRANSFER', 'CARD', 'OTHER')),
    status TEXT NOT NULL CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'EXPIRED', 'CANCELLED')),
    provider_name TEXT,
    provider_transaction_id TEXT,
    qr_code_url TEXT,
    created_at_epoch_millis BIGINT NOT NULL,
    expires_at_epoch_millis BIGINT,
    paid_at_epoch_millis BIGINT,
    reviewed_by_user_id TEXT REFERENCES users(id),
    reviewed_at_epoch_millis BIGINT,
    review_note TEXT
);

ALTER TABLE payments ADD COLUMN IF NOT EXISTS reviewed_by_user_id TEXT REFERENCES users(id);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS reviewed_at_epoch_millis BIGINT;
ALTER TABLE payments ADD COLUMN IF NOT EXISTS review_note TEXT;

UPDATE campaigns c
SET reserved_tree_count = COALESCE(
    (
        SELECT SUM(d.tree_count)
        FROM donations d
        JOIN payments p ON p.donation_id = d.id
        WHERE d.campaign_id = c.id
          AND d.status = 'PENDING_PAYMENT'
          AND p.status = 'PENDING'
          AND (p.expires_at_epoch_millis IS NULL OR p.expires_at_epoch_millis > (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT)
    ),
    0
)::INTEGER;

CREATE TABLE IF NOT EXISTS funded_trees (
    id TEXT PRIMARY KEY,
    donation_id TEXT NOT NULL REFERENCES donations(id),
    campaign_id TEXT NOT NULL REFERENCES campaigns(id),
    owner_user_id TEXT NOT NULL REFERENCES users(id),
    tree_type TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('PLANNED', 'PLANTED', 'GROWING', 'NEEDS_ATTENTION', 'DEAD')),
    planted_at_epoch_millis BIGINT,
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    image_url TEXT,
    last_updated_at_epoch_millis BIGINT
);

CREATE TABLE IF NOT EXISTS tree_updates (
    id TEXT PRIMARY KEY,
    tree_id TEXT NOT NULL REFERENCES funded_trees(id) ON DELETE CASCADE,
    status TEXT NOT NULL CHECK (status IN ('PLANNED', 'PLANTED', 'GROWING', 'NEEDS_ATTENTION', 'DEAD')),
    message TEXT NOT NULL,
    recorded_at_epoch_millis BIGINT NOT NULL,
    image_url TEXT,
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION
);

CREATE TABLE IF NOT EXISTS leaf_point_transactions (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES users(id),
    points_change INTEGER NOT NULL,
    type TEXT NOT NULL CHECK (type IN ('EARNED', 'REDEEMED', 'EXPIRED', 'ADJUSTED')),
    description TEXT NOT NULL,
    donation_id TEXT REFERENCES donations(id),
    reward_id TEXT,
    expires_at_epoch_millis BIGINT,
    created_at_epoch_millis BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS leaf_rewards (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    description TEXT NOT NULL,
    image_url TEXT,
    cost_points INTEGER NOT NULL CHECK (cost_points > 0),
    type TEXT NOT NULL CHECK (type IN ('PHYSICAL', 'DIGITAL')),
    is_limited BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX IF NOT EXISTS idx_campaign_status ON campaigns(status);
CREATE INDEX IF NOT EXISTS idx_donations_user_created ON donations(donor_user_id, created_at_epoch_millis DESC);
CREATE INDEX IF NOT EXISTS idx_funded_trees_owner ON funded_trees(owner_user_id);
CREATE INDEX IF NOT EXISTS idx_leaf_transactions_user_created ON leaf_point_transactions(user_id, created_at_epoch_millis DESC);
CREATE INDEX IF NOT EXISTS idx_payments_pending_expiry ON payments(status, expires_at_epoch_millis);

INSERT INTO organizers (id, name, is_verified, instagram_url, focus_area)
VALUES
    ('teamtrees', 'TeamTrees', TRUE, NULL, NULL),
    ('ksdae', 'KSDAE', TRUE, 'https://www.instagram.com/ksdae', 'Konservasi SDA & Ekosistem')
ON CONFLICT (id) DO NOTHING;

INSERT INTO tree_species (id, name, scientific_name, description, co2_kg_per_year, growth_min_meters_per_year, growth_max_meters_per_year)
VALUES
    ('trembesi', 'Trembesi', 'Samanea saman', 'Fast-growing shade tree with rapid canopy formation and high CO2 absorption.', 28448.0, 2.0, 3.0),
    ('sukun', 'Sukun', 'Artocarpus altilis', 'Native breadfruit tree with ecological value, supporting local biodiversity and provides shade cover in restored forest zones.', 9100.0, 1.0, 2.0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO campaigns (
    id, title, description, location, category, image_url, organizer_id, is_land_verified,
    price_per_tree, points_per_tree, target_tree_count, funded_tree_count, reserved_tree_count, planted_tree_count,
    status, submitted_at_epoch_millis, approved_at_epoch_millis, starts_at_epoch_millis, ends_at_epoch_millis
)
VALUES
    (
      'demak-mangroves', 'Restore the Mangroves of Demak',
      'Support mangrove restoration in Demak, Central Java.',
      'Demak, Central Java', 'COASTAL', NULL, 'teamtrees', TRUE,
      15000, 50, 4000, 2760, 0, 2760, 'ACTIVE',
      1782864000000, 1783209600000, 1785542400000, 1816992000000
    ),
    (
      'kalimantan-forest', 'Restore the Kalimantan Forest',
      'Kalimantan lowland restoration through native species planting to support ecosystem recovery, biodiversity, and long-term forest resilience. This campaign restores degraded forest areas in Kalimantan''s lowlands through a combination of Trembesi and Sukun planting. Trembesi provides rapid canopy formation and high CO2 absorption, while Sukun contributes shade cover and ecological diversity. The campaign runs from September 2026 to August 2027.',
      'Kalimantan, Indonesia', 'FOREST', NULL, 'ksdae', TRUE,
      15000, 50, 5000, 620, 0, 620, 'ACTIVE',
      1787011200000, 1787270400000, 1788220800000, 1819670400000
    )
ON CONFLICT (id) DO NOTHING;

INSERT INTO campaign_species (campaign_id, species_id, display_order)
VALUES
    ('demak-mangroves', 'trembesi', 0),
    ('kalimantan-forest', 'trembesi', 0),
    ('kalimantan-forest', 'sukun', 1)
ON CONFLICT (campaign_id, species_id) DO NOTHING;
