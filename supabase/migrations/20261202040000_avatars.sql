-- Profile pictures: a preset 豚豚 ("pose:<id>") or an uploaded photo ("img:<path>").
alter table public.profiles add column if not exists avatar text not null default '';

-- Photos live in a public bucket so family members can show them without signing each URL.
-- Paths: <user_id>/<timestamp>.jpg
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('avatars', 'avatars', true, 1048576, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do update set public = true, file_size_limit = excluded.file_size_limit;

create policy "avatars: upload own" on storage.objects
  for insert to authenticated
  with check (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "avatars: delete own" on storage.objects
  for delete to authenticated
  using (bucket_id = 'avatars' and owner = (select auth.uid()));
