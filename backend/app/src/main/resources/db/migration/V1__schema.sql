CREATE TABLE rule_sets(id text PRIMARY KEY, name text NOT NULL);
CREATE TABLE rule_versions(
 id text PRIMARY KEY, rule_set_id text REFERENCES rule_sets NOT NULL,
 state text NOT NULL CHECK(state IN ('draft','in_review','approved','active','superseded','retired')),
 spec jsonb NOT NULL, approver text, approved_at timestamptz, activated_at timestamptz,
 created_at timestamptz DEFAULT now(), CHECK(approver IS NULL OR lower(approver)<>lower(spec->>'author')));
CREATE UNIQUE INDEX single_active ON rule_versions(rule_set_id) WHERE state='active';
CREATE VIEW rules AS SELECT id AS rule_version_id, r->>'kind' AS template,r->>'type' AS segment,
 (r->>'priority')::int AS priority,r->'params' AS parameters,r->>'citation' AS citation,(r->>'reviewBy')::date AS review_by
 FROM rule_versions CROSS JOIN LATERAL jsonb_array_elements(spec->'rules') r;
CREATE TABLE calendars(id text PRIMARY KEY, spec jsonb NOT NULL);
CREATE TABLE accounts(id text PRIMARY KEY, snapshot jsonb NOT NULL);
CREATE TABLE account_migrations(id bigserial PRIMARY KEY,account_id text REFERENCES accounts, migrated_on date NOT NULL,version text REFERENCES rule_versions, reason text NOT NULL,actor text NOT NULL);
CREATE TABLE decisions(id bigserial PRIMARY KEY, title text NOT NULL, input_snapshot jsonb NOT NULL, input_hash text NOT NULL, context jsonb NOT NULL, result jsonb NOT NULL, supersedes bigint UNIQUE REFERENCES decisions,reason text,actor text NOT NULL,created_at timestamptz DEFAULT now(), CHECK(supersedes IS NULL OR length(trim(reason))>0 AND reason IS NOT NULL));
CREATE TABLE shadow_runs(id bigserial PRIMARY KEY,candidate text REFERENCES rule_versions,baseline text REFERENCES rule_versions,fingerprint text NOT NULL,report jsonb NOT NULL,actor text NOT NULL,created_at timestamptz DEFAULT now());
CREATE TABLE activations(id bigserial PRIMARY KEY,version text REFERENCES rule_versions,effective date UNIQUE NOT NULL,shadow_id bigint REFERENCES shadow_runs,actor text NOT NULL,reason text NOT NULL,created_at timestamptz DEFAULT now());
CREATE TABLE golden_cases(id int PRIMARY KEY,fixture jsonb NOT NULL);
CREATE TABLE eval_runs(id bigserial PRIMARY KEY,metrics jsonb NOT NULL,created_at timestamptz DEFAULT now());
CREATE TABLE audit_log(id bigserial PRIMARY KEY,event_type text NOT NULL,entity text NOT NULL,actor text NOT NULL,payload text NOT NULL,previous_hash text NOT NULL,entry_hash text UNIQUE NOT NULL,created_at timestamptz DEFAULT now());
CREATE FUNCTION immutable_row() RETURNS trigger AS $$ BEGIN RAISE EXCEPTION 'Append-only record'; END; $$ LANGUAGE plpgsql;
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['decisions','audit_log','shadow_runs','activations','eval_runs','calendars','golden_cases','accounts','account_migrations'] LOOP
 EXECUTE format('CREATE TRIGGER no_edit BEFORE UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION immutable_row()',t);
 END LOOP;
END $$;
CREATE FUNCTION freeze_policy() RETURNS trigger AS $$ BEGIN
 IF NEW.spec IS DISTINCT FROM OLD.spec OR NEW.id<>OLD.id THEN RAISE EXCEPTION 'Author a new version'; END IF;
 RETURN NEW;END; $$ LANGUAGE plpgsql;
CREATE TRIGGER no_policy_rewrite BEFORE UPDATE ON rule_versions FOR EACH ROW EXECUTE FUNCTION freeze_policy();
