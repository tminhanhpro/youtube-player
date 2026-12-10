-- =====================================================================================================
-- YOUTUBE PLAYER - DONG BO + USER (HO SO) + MA KHOI PHUC.  1 FILE DUNG CHUNG cho app TV (Tizen) va app Android.
-- Chay 1 LAN trong Supabase > SQL Editor > New query > Run.
-- Da chay BAN CU nao roi (ban cua app TV hay ban cua app Android) thi chay lai file nay cung duoc:
-- an toan, khong mat du lieu, tu dong chuyen cac ma da doi cua ban cu sang cach moi.
--
-- Gom 3 phan:
--   A) DONG BO   : bang sync_rooms (1 ma khoi phuc = 1 dong du lieu: yeu thich, kenh, lich su...)
--                  ham sync_get / sync_put / sync_resolve
--   B) USER      : bang sync_accounts (ten + mat khau -> ma khoi phuc; ten khong trung nhau)
--                  ham acct_create / acct_login / acct_rename / acct_setpass
--   C) TUY CHINH MA KHOI PHUC: bang sync_code_alias (ma cu -> ma moi)
--                  ham sync_rename_code (doi that ma) ; acct_recode = ten cu cua ham do (giu cho app TV doi cu)
--
-- Quy tac chung cua ca 2 app:
--   * sync_get(ma) tra ve du lieu cua ma. Neu ma do DA DUOC DOI sang ma khac thi tra ve {"moved_to":"MA_MOI"}
--     -> app tu chuyen sang ma moi, khong mat dong bo.
--   * Ma cu van dung duoc o moi cho can ma: nhap ma khoi phuc, doi ten, doi mat khau, doi ma lan nua.
--   * Cac bang BAT RLS va KHONG co policy => nguoi la khong doc / liet ke duoc bang. App chi goi cac ham ben duoi.
--   * Mat khau chi de tranh trung ho so, khong phai bao mat cao: dung mat khau don gian, DUNG dung lai mat khau quan trong.
-- =====================================================================================================


-- =====================================================================================================
-- 0) BANG
-- =====================================================================================================
create table if not exists public.sync_rooms (
  code       text primary key,
  data       jsonb not null default '{}'::jsonb,
  updated_at timestamptz not null default now()
);
alter table public.sync_rooms drop constraint if exists sync_rooms_code_check;
alter table public.sync_rooms add constraint sync_rooms_code_check check (code ~ '^[A-Z0-9]{6,20}$');
alter table public.sync_rooms enable row level security;

create table if not exists public.sync_accounts (
  name_key   text primary key,                 -- ten da chuan hoa (chu thuong, khong dau) => khong trung nhau
  name       text not null,                    -- ten hien thi
  pass_hash  text not null,
  code       text not null unique,             -- ma khoi phuc hien tai cua ho so
  created_at timestamptz not null default now()
);
alter table public.sync_accounts enable row level security;

-- Ma cu da doi -> ma moi (de TV nao con dung ma cu tu dong chuyen sang ma moi)
create table if not exists public.sync_code_alias (
  old_code   text primary key,
  new_code   text not null,
  created_at timestamptz not null default now()
);
alter table public.sync_code_alias enable row level security;


-- =====================================================================================================
-- 1) HAM NOI BO: tim ma that sau khi doi (di theo chuoi ma cu -> ma moi, toi da 8 buoc). Khong cap quyen cho app.
-- =====================================================================================================
create or replace function public.yp_final_code(p_code text)
returns text
language plpgsql
stable
security definer
set search_path = public
as $$
declare c text := upper(p_code); n text; i int := 0;
begin
  loop
    select new_code into n from public.sync_code_alias where old_code = c;
    exit when n is null or i >= 8;
    c := n;
    i := i + 1;
  end loop;
  return c;
end;
$$;


-- =====================================================================================================
-- 2) NANG CAP TU BAN CU CUA APP TV: ban do doi ma bang 1 dong "{moved_to: MA_MOI}" trong sync_rooms.
--    Chuyen het sang bang sync_code_alias roi xoa dong tam. Chay lai nhieu lan van an toan.
-- =====================================================================================================
insert into public.sync_code_alias (old_code, new_code)
select code, upper(data->>'moved_to')
from public.sync_rooms
where (data - 'moved_to') = '{}'::jsonb
  and (data->>'moved_to') ~ '^[A-Za-z0-9]{6,20}$'
  and upper(data->>'moved_to') <> code
on conflict (old_code) do nothing;

delete from public.sync_rooms r
where (r.data - 'moved_to') = '{}'::jsonb
  and (r.data->>'moved_to') ~ '^[A-Za-z0-9]{6,20}$'
  and exists (select 1 from public.sync_code_alias a where a.old_code = r.code);

-- Lam phang chuoi ma cu (A->B, B->C thanh A->C, B->C) cho gon
update public.sync_code_alias
set new_code = public.yp_final_code(new_code)
where new_code <> public.yp_final_code(new_code)
  and public.yp_final_code(new_code) <> old_code;


-- =====================================================================================================
-- A) DONG BO
-- =====================================================================================================
-- Doc du lieu cua ma. Ma da doi -> {"moved_to":"MA_MOI"}. Ma chua co -> null.
create or replace function public.sync_get(p_code text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare c text := upper(p_code); f text; d jsonb;
begin
  f := public.yp_final_code(c);
  if f <> c then
    return jsonb_build_object('moved_to', f);
  end if;
  select data into d from public.sync_rooms where code = c;
  return d;
end;
$$;

-- Ghi du lieu cua ma. Ma da doi thi tu choi ('code moved') de khong ghi de len du lieu moi; app se tu chuyen sang ma moi roi ghi lai.
create or replace function public.sync_put(p_code text, p_data jsonb)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if p_code !~ '^[A-Z0-9]{6,20}$' then raise exception 'bad code'; end if;
  if pg_column_size(p_data) > 8000000 then raise exception 'data too big'; end if;
  if (p_data->>'moved_to') is not null then raise exception 'bad data'; end if;
  if exists (select 1 from public.sync_code_alias where old_code = p_code) then raise exception 'code moved'; end if;
  insert into public.sync_rooms (code, data, updated_at) values (p_code, p_data, now())
  on conflict (code) do update set data = excluded.data, updated_at = now();
end;
$$;

-- Ma cu da doi -> tra ve ma moi (null = khong phai ma da doi).
create or replace function public.sync_resolve(p_code text)
returns text
language sql
stable
security definer
set search_path = public
as $$
  select nullif(public.yp_final_code(p_code), upper(p_code));
$$;


-- =====================================================================================================
-- B) USER (HO SO): ten + mat khau -> ma khoi phuc
-- =====================================================================================================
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
  if exists (select 1 from public.sync_rooms where code = p_code)
     or exists (select 1 from public.sync_code_alias where old_code = p_code) then raise exception 'code taken'; end if;
  insert into public.sync_accounts (name_key, name, pass_hash, code)
  values (p_key, p_name, md5('yp:' || p_pass), p_code);
  return true;
exception when unique_violation then
  return false;
end;
$$;

-- Dang nhap bang ten + mat khau. Dung -> tra ve {name, code} (code la ma HIEN TAI, ke ca sau khi doi ma); sai -> null.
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

-- Doi ten ho so (can ma khoi phuc cua ho so do; ma cu da doi van dung duoc).
-- Tra ve true = doi duoc, false = ten moi da co nguoi dung hoac khong tim thay ho so.
create or replace function public.acct_rename(p_code text, p_name text, p_key text)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare old_key text;
begin
  if p_key !~ '^[a-z0-9 ]{1,40}$' or length(trim(p_name)) = 0 or length(p_name) > 40 then raise exception 'bad name'; end if;
  select name_key into old_key from public.sync_accounts where code = public.yp_final_code(p_code);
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

-- Doi mat khau (can ma khoi phuc cua ho so do; ma cu da doi van dung duoc).
create or replace function public.acct_setpass(p_code text, p_pass text)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare k text;
begin
  if length(p_pass) < 3 or length(p_pass) > 40 then raise exception 'bad pass'; end if;
  select name_key into k from public.sync_accounts where code = public.yp_final_code(p_code);
  if k is null then return false; end if;
  update public.sync_accounts set pass_hash = md5('yp:' || p_pass) where name_key = k;
  return true;
end;
$$;


-- =====================================================================================================
-- C) TUY CHINH MA KHOI PHUC: doi THAT ma. Du lieu dong bo + ho so chuyen sang ma moi, ma cu thanh bi danh (chuyen huong).
-- Tra ve: 'ok' = da doi | 'taken' = ma moi da co nguoi dung | 'notfound' = ma cu khong ton tai | 'same' = trung ma hien tai
-- =====================================================================================================
create or replace function public.sync_rename_code(p_old text, p_new text)
returns text
language plpgsql
security definer
set search_path = public
as $$
declare o text; n text := upper(p_new);
begin
  if upper(p_old) !~ '^[A-Z0-9]{6,20}$' or n !~ '^[A-Z0-9]{6,20}$' then raise exception 'bad code'; end if;
  o := public.yp_final_code(p_old);                 -- ma cu da doi truoc do thi lay ma hien tai that
  if o = n then return 'same'; end if;
  if not exists (select 1 from public.sync_rooms where code = o)
     and not exists (select 1 from public.sync_accounts where code = o) then return 'notfound'; end if;
  if exists (select 1 from public.sync_rooms where code = n)
     or exists (select 1 from public.sync_accounts where code = n) then return 'taken'; end if;
  -- ma moi dang la bi danh cua ho so KHAC -> khong cho chiem; neu chinh la ma cu cua ho so nay thi cho lay lai
  if exists (select 1 from public.sync_code_alias where old_code = n) and public.yp_final_code(n) <> o then return 'taken'; end if;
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

-- Ten cu cua ham tren (app TV doi cu van goi ten nay) -> chay cung 1 ham, de 2 app luon khop nhau.
create or replace function public.acct_recode(p_old text, p_new text)
returns text
language sql
security definer
set search_path = public
as $$
  select public.sync_rename_code(p_old, p_new);
$$;


-- =====================================================================================================
-- QUYEN: chi cho app (khoa anon) goi cac ham, khong cho doc bang
-- =====================================================================================================
revoke all on function public.yp_final_code(text) from public;
revoke all on function public.sync_get(text) from public;
revoke all on function public.sync_put(text, jsonb) from public;
revoke all on function public.sync_resolve(text) from public;
revoke all on function public.acct_create(text, text, text, text) from public;
revoke all on function public.acct_login(text, text) from public;
revoke all on function public.acct_rename(text, text, text) from public;
revoke all on function public.acct_setpass(text, text) from public;
revoke all on function public.sync_rename_code(text, text) from public;
revoke all on function public.acct_recode(text, text) from public;
grant execute on function public.sync_get(text) to anon;
grant execute on function public.sync_put(text, jsonb) to anon;
grant execute on function public.sync_resolve(text) to anon;
grant execute on function public.acct_create(text, text, text, text) to anon;
grant execute on function public.acct_login(text, text) to anon;
grant execute on function public.acct_rename(text, text, text) to anon;
grant execute on function public.acct_setpass(text, text) to anon;
grant execute on function public.sync_rename_code(text, text) to anon;
grant execute on function public.acct_recode(text, text) to anon;

-- Bao Supabase nap lai danh sach ham ngay
notify pgrst, 'reload schema';
