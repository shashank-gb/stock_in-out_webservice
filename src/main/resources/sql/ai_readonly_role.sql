-- =============================================================================
-- Supabase / PostgreSQL Read-Only Role Setup for Phase 1 "Ask AI" Analytics
-- Run this script once in the Supabase SQL Editor as postgres/admin.
-- Replace '<STRONG_UNIQUE_PASSWORD>' with a strong generated password and store
-- it in AI_DB_PASSWORD (env var or application-secrets.yml).
-- =============================================================================

-- 1. Create dedicated read-only login role
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_readonly_user') THEN
        CREATE ROLE ai_readonly_user WITH LOGIN PASSWORD '<STRONG_UNIQUE_PASSWORD>' NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION;
    END IF;
END
$$;

-- 2. Enforce read-only transactions and short timeouts at the role level
--    (Works reliably with Supabase Supavisor Transaction Pooler on port 6543)
ALTER ROLE ai_readonly_user SET default_transaction_read_only = on;
ALTER ROLE ai_readonly_user SET statement_timeout = '5s';
ALTER ROLE ai_readonly_user SET idle_in_transaction_session_timeout = '10s';
ALTER ROLE ai_readonly_user SET search_path = public;

-- 3. Restrict schema privileges to read-only access on public
GRANT CONNECT ON DATABASE postgres TO ai_readonly_user;
REVOKE CREATE ON SCHEMA public FROM ai_readonly_user;
GRANT USAGE ON SCHEMA public TO ai_readonly_user;

-- Explicitly revoke any inherited write privileges on all current & future tables
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM ai_readonly_user;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM ai_readonly_user;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public FROM ai_readonly_user;

-- 4. Grant SELECT ONLY on the exact 6 Stock In & Out tables
GRANT SELECT ON TABLE public.materials TO ai_readonly_user;
GRANT SELECT ON TABLE public.brands TO ai_readonly_user;
GRANT SELECT ON TABLE public.products TO ai_readonly_user;
GRANT SELECT ON TABLE public.transactions TO ai_readonly_user;
GRANT SELECT ON TABLE public.transaction_items TO ai_readonly_user;
GRANT SELECT ON TABLE public.stock_ledger TO ai_readonly_user;

-- Explicitly ensure write privileges are denied on those tables
REVOKE INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER ON TABLE
    public.materials,
    public.brands,
    public.products,
    public.transactions,
    public.transaction_items,
    public.stock_ledger
FROM ai_readonly_user;

-- 5. Supabase Row-Level Security (RLS) note:
--    If RLS is enabled on any of these tables, uncomment the policies below:
--
-- CREATE POLICY "ai_readonly_select_materials" ON public.materials FOR SELECT TO ai_readonly_user USING (true);
-- CREATE POLICY "ai_readonly_select_brands" ON public.brands FOR SELECT TO ai_readonly_user USING (true);
-- CREATE POLICY "ai_readonly_select_products" ON public.products FOR SELECT TO ai_readonly_user USING (true);
-- CREATE POLICY "ai_readonly_select_transactions" ON public.transactions FOR SELECT TO ai_readonly_user USING (true);
-- CREATE POLICY "ai_readonly_select_transaction_items" ON public.transaction_items FOR SELECT TO ai_readonly_user USING (true);
-- CREATE POLICY "ai_readonly_select_stock_ledger" ON public.stock_ledger FOR SELECT TO ai_readonly_user USING (true);
--
-- 6. Supabase Connection Note:
--    When connecting via Supavisor Transaction Pooler (port 6543), use username format:
--      ai_readonly_user.<YOUR_SUPABASE_PROJECT_REF>
--    (via AI_DB_USERNAME) and keep `?prepareThreshold=0` on the shared SUPABASE_DB_URL / SPRING_DATASOURCE_URL.
