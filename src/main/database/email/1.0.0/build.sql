create table email (
  id bigint generated always as identity primary key not null,
  from_email varchar(200) not null,
  subject varchar(200) not null,
  to_list varchar(200) not null,
  cc_list varchar(200) not null,
  body varchar(10000) not null,
  status char(9) not null check (status in ('SUBMITTED', 'SENT', 'FAILED'))
);

create table attachment (
  id bigint generated always as identity primary key not null,
  email_id bigint not null references email (id),
  name varchar(100) not null,
  content bytea
);






