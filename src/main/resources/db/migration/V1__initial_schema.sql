-- ============================================================================
-- Kubernetes Intelligent Pod Health Operator - Database Schema
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- Clusters
CREATE TABLE clusters (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name            VARCHAR(255) NOT NULL,
    environment     VARCHAR(50) NOT NULL DEFAULT 'production',
    provider        VARCHAR(50) NOT NULL DEFAULT 'kubernetes',
    api_server_url  VARCHAR(512),
    version         VARCHAR(50),
    status          VARCHAR(50) NOT NULL DEFAULT 'Active',
    region          VARCHAR(100),
    labels          JSONB DEFAULT '{}',
    metadata        JSONB DEFAULT '{}',
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    deleted_at      TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uq_cluster_name UNIQUE (name)
);

-- Namespaces
CREATE TABLE namespaces (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    cluster_id      UUID NOT NULL REFERENCES clusters(id) ON DELETE CASCADE,
    name            VARCHAR(253) NOT NULL,
    status          VARCHAR(50) DEFAULT 'Active',
    labels          JSONB DEFAULT '{}',
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_namespace_per_cluster UNIQUE (cluster_id, name)
);

-- Workloads (Deployments, StatefulSets, DaemonSets)
CREATE TABLE workloads (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    cluster_id      UUID NOT NULL REFERENCES clusters(id) ON DELETE CASCADE,
    namespace_id    UUID NOT NULL REFERENCES namespaces(id) ON DELETE CASCADE,
    name            VARCHAR(253) NOT NULL,
    kind            VARCHAR(50) NOT NULL,
    labels          JSONB DEFAULT '{}',
    annotations     JSONB DEFAULT '{}',
    current_replicas INTEGER DEFAULT 0,
    desired_replicas  INTEGER DEFAULT 0,
    min_replicas    INTEGER DEFAULT 1,
    max_replicas    INTEGER DEFAULT 100,
    status          VARCHAR(50) DEFAULT 'Active',
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_workload_per_namespace UNIQUE (cluster_id, namespace_id, name, kind)
);

-- Pods
CREATE TABLE pods (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    cluster_id      UUID NOT NULL REFERENCES clusters(id) ON DELETE CASCADE,
    namespace_id    UUID NOT NULL REFERENCES namespaces(id) ON DELETE CASCADE,
    workload_id     UUID REFERENCES workloads(id) ON DELETE SET NULL,
    name            VARCHAR(253) NOT NULL,
    node_name       VARCHAR(253),
    phase           VARCHAR(50),
    pod_ip          VARCHAR(45),
    host_ip         VARCHAR(45),
    service_account VARCHAR(253),
    labels          JSONB DEFAULT '{}',
    annotations     JSONB DEFAULT '{}',
    containers      JSONB DEFAULT '[]',
    status          VARCHAR(50) DEFAULT 'Running',
    is_quarantined  BOOLEAN DEFAULT FALSE,
    quarantine_reason VARCHAR(500),
    started_at      TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_pod_per_namespace UNIQUE (cluster_id, namespace_id, name)
);

CREATE INDEX idx_pods_workload ON pods(workload_id);
CREATE INDEX idx_pods_status ON pods(status);
CREATE INDEX idx_pods_phase ON pods(phase);
CREATE INDEX idx_pods_node ON pods(node_name);

-- Pod Metrics (time-series)
CREATE TABLE pod_metrics (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    pod_id              UUID NOT NULL REFERENCES pods(id) ON DELETE CASCADE,
    cpu_usage_percent   DOUBLE PRECISION DEFAULT 0,
    memory_usage_percent DOUBLE PRECISION DEFAULT 0,
    restart_count        INTEGER DEFAULT 0,
    readiness_probe_passing BOOLEAN DEFAULT TRUE,
    liveness_probe_passing  BOOLEAN DEFAULT TRUE,
    error_log_count     BIGINT DEFAULT 0,
    response_latency_ms DOUBLE PRECISION DEFAULT 0,
    request_success_rate DOUBLE PRECISION DEFAULT 1.0,
    network_rx_bytes    BIGINT DEFAULT 0,
    network_tx_bytes    BIGINT DEFAULT 0,
    filesystem_usage_bytes BIGINT DEFAULT 0,
    collected_at        TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE INDEX idx_pod_metrics_pod_time ON pod_metrics(pod_id, collected_at DESC);
CREATE INDEX idx_pod_metrics_collected ON pod_metrics(collected_at);

-- Health Scores (time-series)
CREATE TABLE health_scores (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    pod_id          UUID NOT NULL REFERENCES pods(id) ON DELETE CASCADE,
    score           DOUBLE PRECISION NOT NULL,
    cpu_score       DOUBLE PRECISION DEFAULT 0,
    memory_score    DOUBLE PRECISION DEFAULT 0,
    restart_score   DOUBLE PRECISION DEFAULT 0,
    probe_score     DOUBLE PRECISION DEFAULT 0,
    error_rate_score DOUBLE PRECISION DEFAULT 0,
    latency_score   DOUBLE PRECISION DEFAULT 0,
    node_health_score DOUBLE PRECISION DEFAULT 100,
    level           VARCHAR(20) NOT NULL,
    calculated_at   TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE INDEX idx_health_scores_pod_time ON health_scores(pod_id, calculated_at DESC);
CREATE INDEX idx_health_scores_calculated ON health_scores(calculated_at);
CREATE INDEX idx_health_scores_level ON health_scores(level);

-- Scaling Events
CREATE TABLE scaling_events (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    cluster_id          UUID NOT NULL REFERENCES clusters(id) ON DELETE CASCADE,
    workload_id         UUID REFERENCES workloads(id) ON DELETE SET NULL,
    workload_name       VARCHAR(253) NOT NULL,
    namespace           VARCHAR(253) NOT NULL,
    workload_kind       VARCHAR(50) NOT NULL,
    action              VARCHAR(50) NOT NULL,
    trigger_reason      VARCHAR(50) NOT NULL,
    current_replicas    INTEGER NOT NULL,
    target_replicas     INTEGER NOT NULL,
    health_score_before DOUBLE PRECISION,
    health_score_after  DOUBLE PRECISION,
    reason              TEXT,
    status              VARCHAR(50) DEFAULT 'PENDING',
    decided_at          TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    executed_at         TIMESTAMP WITH TIME ZONE,
    completed_at        TIMESTAMP WITH TIME ZONE,
    error_message       TEXT,
    created_at          TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE INDEX idx_scaling_events_workload ON scaling_events(workload_name, namespace);
CREATE INDEX idx_scaling_events_action ON scaling_events(action);
CREATE INDEX idx_scaling_events_decided ON scaling_events(decided_at DESC);

-- Incidents
CREATE TABLE incidents (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    cluster_id          UUID REFERENCES clusters(id) ON DELETE SET NULL,
    pod_id              UUID REFERENCES pods(id) ON DELETE SET NULL,
    title               VARCHAR(500) NOT NULL,
    description         TEXT,
    pod_name            VARCHAR(253),
    namespace           VARCHAR(253),
    workload_name       VARCHAR(253),
    severity            VARCHAR(20) NOT NULL DEFAULT 'HIGH',
    status              VARCHAR(20) NOT NULL DEFAULT 'DETECTED',
    affected_containers TEXT[],
    root_cause          TEXT,
    resolution          TEXT,
    detected_at         TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    resolved_at         TIMESTAMP WITH TIME ZONE,
    created_at          TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at          TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE INDEX idx_incidents_status ON incidents(status);
CREATE INDEX idx_incidents_severity ON incidents(severity);
CREATE INDEX idx_incidents_detected ON incidents(detected_at DESC);
CREATE INDEX idx_incidents_pod ON incidents(pod_id);

-- Users
CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    username        VARCHAR(100) NOT NULL,
    email           VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    full_name       VARCHAR(255),
    enabled         BOOLEAN DEFAULT TRUE,
    mfa_enabled     BOOLEAN DEFAULT FALSE,
    last_login_at   TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT uq_users_email UNIQUE (email)
);

-- Roles
CREATE TABLE roles (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name            VARCHAR(50) NOT NULL,
    description     VARCHAR(255),
    permissions     JSONB DEFAULT '[]',
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_roles_name UNIQUE (name)
);

-- User Roles (many-to-many)
CREATE TABLE user_roles (
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id         UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    PRIMARY KEY (user_id, role_id)
);

-- Audit Logs
CREATE TABLE audit_logs (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id         UUID REFERENCES users(id) ON DELETE SET NULL,
    username        VARCHAR(100),
    action          VARCHAR(100) NOT NULL,
    resource_type   VARCHAR(100),
    resource_id     VARCHAR(255),
    details         JSONB DEFAULT '{}',
    ip_address      VARCHAR(45),
    user_agent      VARCHAR(500),
    correlation_id  UUID,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE INDEX idx_audit_logs_user ON audit_logs(user_id);
CREATE INDEX idx_audit_logs_action ON audit_logs(action);
CREATE INDEX idx_audit_logs_created ON audit_logs(created_at DESC);
CREATE INDEX idx_audit_logs_correlation ON audit_logs(correlation_id);

-- Configuration / Settings
CREATE TABLE settings (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    category        VARCHAR(100) NOT NULL,
    key             VARCHAR(255) NOT NULL,
    value           TEXT,
    value_type      VARCHAR(50) DEFAULT 'string',
    description     TEXT,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_settings_key UNIQUE (category, key)
);

-- ============================================================================
-- Seed Data
-- ============================================================================
INSERT INTO roles (name, description, permissions) VALUES
    ('ADMIN', 'Full access to all features', '["*"]'),
    ('PLATFORM_ENGINEER', 'Can manage clusters, pods, scaling, and incidents', '["cluster:read","cluster:write","pod:read","pod:write","scaling:read","scaling:write","incident:read","incident:write","settings:read"]'),
    ('DEVELOPER', 'Can view pods and incidents', '["cluster:read","pod:read","incident:read","scaling:read"]'),
    ('READ_ONLY', 'Read-only access to dashboards', '["cluster:read","pod:read"]');

INSERT INTO settings (category, key, value, value_type, description) VALUES
    ('operator', 'reconciliation_interval_seconds', '30', 'integer', 'How often to reconcile pods'),
    ('operator', 'cooldown_period_seconds', '120', 'integer', 'Cooldown between scaling actions'),
    ('scaling', 'cpu_scale_up_threshold', '75', 'double', 'CPU threshold for scale up'),
    ('scaling', 'memory_scale_up_threshold', '80', 'double', 'Memory threshold for scale up'),
    ('scaling', 'cpu_scale_down_threshold', '30', 'double', 'CPU threshold for scale down'),
    ('scaling', 'memory_scale_down_threshold', '40', 'double', 'Memory threshold for scale down'),
    ('scaling', 'min_replicas', '1', 'integer', 'Minimum replica count'),
    ('scaling', 'max_replicas', '100', 'integer', 'Maximum replica count'),
    ('health', 'cpu_weight', '0.20', 'double', 'CPU weight in health score'),
    ('health', 'memory_weight', '0.20', 'double', 'Memory weight in health score'),
    ('health', 'restart_weight', '0.20', 'double', 'Restart weight in health score'),
    ('health', 'probe_weight', '0.20', 'double', 'Probe weight in health score'),
    ('health', 'error_rate_weight', '0.10', 'double', 'Error rate weight in health score'),
    ('health', 'latency_weight', '0.10', 'double', 'Latency weight in health score');
