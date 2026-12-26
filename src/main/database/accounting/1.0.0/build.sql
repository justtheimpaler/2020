create table account (
  id int primary key not null,
  name varchar(20) not null,
  balance int not null  
);

create table tx (
  id int primary key not null,
  account_id int not null references account (id),
  type varchar(6) not null check (type in ('DEBIT', 'CREDIT')),
  amount int not null check (amount > 0)
);

-- sample data

insert into account (id, name, balance) values
  (101, 'CHK101', 1200),
  (102, 'CHK102', 450),
  (103, 'CHK103', 1650);

insert into tx (id, account_id, type, amount) values
  (1001, 101, 'CREDIT', 1000),
  (1002, 101, 'CREDIT', 300),
  (1003, 101, 'DEBIT', 100),
  
  (1004, 102, 'CREDIT', 200),
  (1005, 102, 'CREDIT', 250),
  
  (1006, 103, 'CREDIT', 2000),
  (1007, 103, 'DEBIT', 100),
  (1008, 103, 'DEBIT', 100),
  (1009, 103, 'DEBIT', 120),
  (1010, 103, 'DEBIT', 50);
  
  
  