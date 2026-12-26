create table clients (
  id int primary key not null,
  name varchar(20) not null,
  vip boolean
);

create table orders (
  id int primary key not null,
  client_id int not null references clients (id),
  purchased date not null,
  amount int not null
);

-- sample data

insert into clients (id, name, vip) values
  (10, 'Anne', true),
  (11, 'Betty', false),
  (12, 'Celeste', true);
 
insert into orders (id, client_id, purchased, amount) values
  (500, 10, '2026-07-01', 150),
  (501, 10, '2026-07-14', 35),
  (502, 11, '2022-08-16', 200),
  (503, 12, '2024-09-22', 5),
  (504, 12, '2025-10-22', 17),
  (505, 12, '2026-11-22', 99);
  

insert into orders (id, client_id, purchased, amount)
select  n,  10 + (n % 3),  date '2026-01-01' + (n % 365),  5 + (n % 196)
from generate_series(506, 3505) as series(n);