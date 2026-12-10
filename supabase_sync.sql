-- =====================================================================================================
-- YOUTUBE PLAYER - DONG BO + HO SO (PROFILE). Chay 1 LAN trong Supabase > SQL Editor > New query > Run.
-- Da chay ban cu roi thi chay lai file nay cung duoc: an toan, khong mat du lieu.
-- Gom 3 phan (them: doi ma khoi phuc - sync_rename_code / sync_resolve):
--   1) Bang sync_rooms  : luu du lieu dong bo (yeu thich, kenh dang ky, lich su...). Moi "ma khoi phuc" la 1 dong.
--   2) Bang sync_accounts: luu TEN + MAT KHAU cua ho so -> ma khoi phuc. Ten khong duoc trung nhau.
-- Hai bang deu BAT RLS va KHONG co policy => nguoi la khong doc / liet ke duoc bang. App chi goi cac ham ben duoi.
-- Mat khau chi de tranh trung ho so, khong phai bao mat cao: dung mat khau don gian, DUNG dung lai mat khau quan trong.
-- =====================================================================================================

-- ---------- 1b) Doi ma khoi phuc (tuy chinh ma) ----------
-- Ma cu duoc ghi vao bang alias de cac TV con dung ma cu TU DONG chuyen sang ma moi o lan dong bo ke tiep.
create table if not exists public.sync_code_alias (
  old_code   text primary key,
  new_code   text not null,
  created_at timestamptz not null default now()
);
alter table public.sync_code_alias enable row level security;

-- ---------- 1) Du lieu dong bo ----------
create table if not exists public.sync_rooms (
  code       text primary key,
  data       jsonb not null default '{}'::jsonb,
  updated_at timestamptz not null default now()
);
alter table public.sync_rooms drop constraint if exists sync_rooms_code_check;
alter table public.sync_rooms add constraint sync_rooms_code_check check (code ~ '^[A-Z0-9]{6,20}$');
alter table public.sync_rooms enable row level security;

create or replace function public.sync_get(p_code text)
returns jsonb
language sql
security definer
set search_path = public
as $$
  select data from public.sync_rooms where code = upper(p_code);
$$;

create or replace function public.sync_put(p_code text, p_data jsonb)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if p_code !~ '^[A-Z0-9]{6,20}$' then raise exception 'bad code'; end if;
  if pg_column_size(p_data) > 8000000 then raise exception 'data too big'; end if;
  if exists (select 1 from public.sync_code_alias where old_code = p_code) then raise exception 'code moved'; end if;
  insert into public.sync_rooms (code, data, updated_at) values (p_code, p_data, now())
  on conflict (code) do update set data = excluded.data, updated_at = now();
end;
$$;

-- ---------- 2) Ho so: ten + mat khau -> ma khoi phuc ----------
create table if not exists public.sync_accounts (
  name_key   text primary key,                 -- ten da chuan hoa (chu thuong, khong dau) => khong trung nhau
  name       text not null,                    -- ten hien thi
  pass_hash  text not null,
  code       text not null unique,             -- ma khoi phuc cua ho so
  created_at timestamptz not null default now()
);
alter table public.sync_accounts enable row level security;

-- Tao ho so moi. Tra ve true = tao duoc, false = ten da co nguoi dung.
create or replace function public.acct_create(p_name text, p_key text, p_pass text, p_code text)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
begin
  if p_key !~ '^[a-z0-9 ]{1,40}$' or length(trim(p_name)) = 0 or length(p_name) > 40 then raise exception 'bad name'; end if;
  if length(p_pass) < 3 or length(p_pass) > 40 then raise exception 'bad pass'; end if;
  if p_code !~ '^[A-Z0-9]{6,20}$' then raise exception 'bad code'; end if;
  insert into public.sync_accounts (name_key, name, pass_hash, code)
  values (p_key, p_name, md5('yp:' || p_pass), p_code);
  return true;
exception when unique_violation then
  return false;
end;
$$;

-- Dang nhap bang ten + mat khau. Dung -> tra ve {name, code}; sai -> null.
create or replace function public.acct_login(p_key text, p_pass text)
returns jsonb
language sql
security definer
set search_path = public
as $$
  select jsonb_build_object('name', name, 'code', code)
  from public.sync_accounts
  where name_key = p_key and pass_hash = md5('yp:' || p_pass);
$$;

-- Doi ten ho so (can biet ma khoi phuc cua ho so do). Tra ve true = doi duoc, false = ten moi da co nguoi dung.
create or replace function public.acct_rename(p_code text, p_name text, p_key text)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare old_key text;
begin
  if p_key !~ '^[a-z0-9 ]{1,40}$' or length(trim(p_name)) = 0 or length(p_name) > 40 then raise exception 'bad name'; end if;
  select name_key into old_key from public.sync_accounts where code = upper(p_code);
  if old_key is null then return false; end if;
  if old_key = p_key then
    update public.sync_accounts set name = p_name where name_key = old_key;
    return true;
  end if;
  update public.sync_accounts set name_key = p_key, name = p_name where name_key = old_key;
  return true;
exception when unique_violation then
  return false;
end;
$$;

-- Doi mat khau (can ma khoi phuc cua ho so do).
create or replace function public.acct_setpass(p_code text, p_pass text)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare k text;
begin
  if length(p_pass) < 3 or length(p_pass) > 40 then raise exception 'bad pass'; end if;
  select name_key into k from public.sync_accounts where code = upper(p_code);
  if k is null then return false; end if;
  update public.sync_accounts set pass_hash = md5('yp:' || p_pass) where name_key = k;
  return true;
end;
$$;


-- ---------- 3) Doi ma khoi phuc: doi THAT ma (du lieu dong bo + tai khoan chuyen sang ma moi, ma cu tro thanh bi danh) ----------
-- Tra ve: 'ok' = da doi | 'taken' = ma moi da co nguoi dung | 'notfound' = ma cu khong ton tai | 'same' = trung ma cu
create or replace function public.sync_rename_code(p_old text, p_new text)
returns text
language plpgsql
security definer
set search_path = public
as $$
declare o text := upper(p_old); n text := upper(p_new);
begin
  if o !~ '^[A-Z0-9]{6,20}$' or n !~ '^[A-Z0-9]{6,20}$' then raise exception 'bad code'; end if;
  if o = n then return 'same'; end if;
  if not exists (select 1 from public.sync_rooms where code = o)
     and not exists (select 1 from public.sync_accounts where code = o) then return 'notfound'; end if;
  if exists (select 1 from public.sync_rooms where code = n)
     or exists (select 1 from public.sync_accounts where code = n) then return 'taken'; end if;
  -- ma moi dang la bi danh cua ma khac -> khong cho chiem; neu chinh la ma cu cua ho so nay thi cho lay lai
  if exists (select 1 from public.sync_code_alias where old_code = n and new_code <> o) then return 'taken'; end if;
  delete from public.sync_code_alias where old_code = n;
  update public.sync_rooms set code = n, updated_at = now() where code = o;
  update public.sync_accounts set code = n where code = o;
  update public.sync_code_alias set new_code = n where new_code = o;
  insert into public.sync_code_alias (old_code, new_code) values (o, n)
  on conflict (old_code) do update set new_code = excluded.new_code;
  return 'ok';
exception when unique_violation then
  return 'taken';
end;
$$;

-- Ma cu da doi -> tra ve ma moi (null = khong phai ma da doi).
create or replace function public.sync_resolve(p_code text)
returns text
language sql
security definer
set search_path = public
as $$
  select new_code from public.sync_code_alias where old_code = upper(p_code);
$$;

-- ---------- Quyen: chi cho app (khoa anon) goi cac ham, khong cho doc bang ----------
revoke all on function public.sync_get(text) from public;
revoke all on function public.sync_put(text, jsonb) from public;
revoke all on function public.acct_create(text, text, text, text) from public;
revoke all on function public.acct_login(text, text) from public;
revoke all on function public.acct_rename(text, text, text) from public;
revoke all on function public.acct_setpass(text, text) from public;
revoke all on function public.sync_rename_code(text, text) from public;
revoke all on function public.sync_resolve(text) from public;
grant execute on function public.sync_get(text) to anon;
grant execute on function public.sync_put(text, jsonb) to anon;
grant execute on function public.acct_create(text, text, text, text) to anon;
grant execute on function public.acct_login(text, text) to anon;
grant execute on function public.acct_rename(text, text, text) to anon;
grant execute on function public.acct_setpass(text, text) to anon;
grant execute on function public.sync_rename_code(text, text) to anon;
grant execute on function public.sync_resolve(text) to anon;
