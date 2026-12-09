-- In-app updates: the app asks this table for the newest version and downloads its APK
-- from the public `app-releases` bucket. Only the release workflow (service role) writes here;
-- everyone, signed in or not, can read it, since an update check happens before login too.
-- Additive only: nothing existing changes.

create table if not exists public.app_releases (
  version_code int primary key check (version_code > 0),
  version_name text not null check (length(version_name) <= 40),
  -- What is new, one point per line; shown in the 「豚豚有新版本啦」 card.
  notes text not null default '' check (length(notes) <= 2000),
  -- Path inside the app-releases bucket, e.g. tuntun-0.1.90.apk
  apk_path text not null check (length(apk_path) <= 200),
  size bigint not null default 0 check (size >= 0),
  -- Hex SHA-256 of the APK; the app refuses a download that does not match.
  sha256 text not null check (sha256 ~ '^[0-9a-f]{64}$'),
  -- Set false to pull a bad release; phones then see the one before it.
  published boolean not null default true,
  created_at timestamptz not null default now()
);

create index if not exists app_releases_published_idx on public.app_releases (published, version_code desc);

alter table public.app_releases enable row level security;

create policy "app_releases: anyone reads published" on public.app_releases
  for select to anon, authenticated using (published);

revoke insert, update, delete on public.app_releases from anon, authenticated;
grant select on public.app_releases to anon, authenticated;

-- Public bucket: an APK is not secret (the repository is public), and a plain URL downloads
-- fastest. Uploads need the service role, which bypasses storage policies.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('app-releases', 'app-releases', true, 104857600, array['application/vnd.android.package-archive', 'application/octet-stream'])
on conflict (id) do update set public = true, file_size_limit = excluded.file_size_limit, allowed_mime_types = excluded.allowed_mime_types;
