ALTER TABLE ai_insights ADD COLUMN subject_key VARCHAR(255);

CREATE TABLE ai_insight_feedback (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    relevant_period DATE NOT NULL,
    subject_key VARCHAR(255) NOT NULL,
    action VARCHAR(16) NOT NULL CHECK (action IN ('DISMISSED', 'EXPECTED')),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, relevant_period, subject_key)
);

CREATE OR REPLACE FUNCTION mark_ai_insights_stale(p_user_id UUID, p_period DATE)
RETURNS VOID LANGUAGE SQL AS $$
    INSERT INTO user_ai_refresh_state (
        user_id, relevant_period, current_data_version, processed_data_version,
        status, next_eligible_at, updated_at
    ) VALUES (
        p_user_id, DATE_TRUNC('month', p_period)::DATE, 1, 0,
        'PENDING', NOW(), NOW()
    )
    ON CONFLICT (user_id, relevant_period) DO UPDATE
    SET current_data_version = user_ai_refresh_state.current_data_version + 1,
        status = 'PENDING',
        next_eligible_at = GREATEST(user_ai_refresh_state.next_eligible_at, NOW()),
        last_error_category = NULL,
        updated_at = NOW();
$$;
