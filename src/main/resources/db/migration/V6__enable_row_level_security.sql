-- RLS na wszystkich tabelach w schemacie `public`, BEZ żadnych polityk — celowo.
--
-- Supabase wystawia schemat `public` przez PostgREST. Bez RLS klucz `anon` (i każdy `authenticated`)
-- mógłby czytać i zapisywać profil czytelnika, feedback i wydania. Włączone RLS bez polityk to
-- deny-all dla `anon` i `authenticated`: te tabele są wyłącznie serwerowe.
--
-- Zachowanie aplikacji się nie zmienia: batch łączy się jako właściciel tabel (ta sama rola
-- `postgres`, którą Flyway je zakłada), a właściciel omija RLS, dopóki nie ma FORCE ROW LEVEL
-- SECURITY. Receiver (`receiver/index.ts`) pisze kluczem `service_role`, który ma BYPASSRLS.
-- Polityka dla klienta to osobna decyzja i osobna migracja — tu nie ma żadnej.
ALTER TABLE reports            ENABLE ROW LEVEL SECURITY;
ALTER TABLE feedback           ENABLE ROW LEVEL SECURITY;
ALTER TABLE reader_profile     ENABLE ROW LEVEL SECURITY;
ALTER TABLE edition_inputs     ENABLE ROW LEVEL SECURITY;
ALTER TABLE edition_deliveries ENABLE ROW LEVEL SECURITY;
