<!-- TOC -->
* [Anomaly](#anomaly)
* [How it works](#how-it-works)
* [How to use](#how-to-use)
    * [Further Resources](#further-resources)
* [Building and Running](#building-and-running)
    * [Prerequisites](#prerequisites)
        * [Building](#building)
        * [Running](#running)
    * [Install the JDK](#install-the-jdk)
    * [Database Setup](#database-setup)
        * [PostgreSQL Setup](#postgresql-setup)
        * [CockroachDB Setup](#cockroachdb-setup)
            * [Docker Setup](#docker-setup)
            * [Manual Setup](#manual-setup)
        * [MySQL Setup](#mysql-setup)
        * [Oracle Setup](#oracle-setup)
    * [Building](#building-1)
    * [Running](#running-1)
* [Testing](#testing)
* [Workloads](#workloads)
    * [Non-Repeatable Read (P2)](#non-repeatable-read-p2)
    * [Phantom Read (P3)](#phantom-read-p3)
    * [Lost Update (P4)](#lost-update-p4)
    * [Read Skew (A5a)](#read-skew-a5a)
    * [Write Skew (A5b)](#write-skew-a5b)
* [Terms of Use](#terms-of-use)
<!-- TOC -->

# Anomaly

[![Java CI with Maven](https://github.com/kai-niemi/anomaly/actions/workflows/maven.yml/badge.svg?branch=main)](https://github.com/kai-niemi/anomaly/actions/workflows/maven.yml)

<img align="left" src="logo.png" width="64"/> 

Anomaly is a small application for comparing transaction isolation levels and locking strategies in CockroachDB,
PostgreSQL, MySQL and Oracle, with a focus on transaction anomalies.

The application measures the impact of different isolation levels and locking strategies on:

- Number of retries and time spent retrying
- Frequency of concurrency errors and transient SQL exceptions (SQLSTATE `40001` or `40P01`)
- Performance when using:
    - Weaker vs. stronger isolation
    - Pessimistic locking using `FOR UPDATE` or `FOR SHARE`
    - Optimistic locking using compare-and-set (CAS)
- Correctness when exposed to:
    - P2 non-repeatable read (fuzzy read)
    - P3 phantom read
    - P4 lost update
    - A5a read skew
    - A5b write skew

The workloads are tested against PostgreSQL and CockroachDB. MySQL and Oracle profiles are provided but are
currently untested.

Isolation levels are characterized by the phenomena they allow or prevent. The SQL standard defines four
isolation levels and describes three read phenomena:

Isolation levels:

- Read Uncommitted
- Read Committed (RC)
- Repeatable Read (RR)
- Serializable

Phenomena:

- Dirty Read
- Non-Repeatable Read
- Phantom Read

Subsequent research in [A Critique of ANSI SQL Isolation Levels](https://www.cs.umb.edu/cs734/CritiqueANSI_Iso.pdf)
(Berenson et al., 1995), and later in
[Weak Consistency: A Generalized Theory and Optimistic Implementations for Distributed Transactions](https://pmg.csail.mit.edu/papers/adya-phd.pdf)
(Adya, 1999), identified limitations in these definitions and described additional isolation levels and phenomena,
including snapshot isolation (SI).

When using weaker isolation levels, it's important to understand which application invariants are exposed to
these anomalies. This project demonstrates how five common anomalies manifest in simple workloads and what
countermeasures can be used to prevent them from violating business rules.

# How it works

Transaction anomalies are visualized by running concurrent transactions against overlapping sets of keys,
creating pathological contention and conflicting orders of operations. Some workloads follow the typical read-modify-write
cycle, which is a magnet for contention in modern business applications. Others use repeated reads or aggregate
queries to expose inconsistencies.

The workloads are centered around a single `account` table simulating bank accounts (more below).
Depending on the workload, consistency checks are performed during execution or at the end of each run to
detect anomalies and verify that the accounts remain in an expected final state without violating business
invariants.

Serializable isolation guarantees that the effects of successfully committed transactions are equivalent to
some serial execution of those transactions. Weaker isolation levels permit certain anomalies unless the
application takes additional measures, such as optimistic or pessimistic locking.

Locking can be effective when reading a value with the intent to write based on that read, but the appropriate
strategy depends on which rows or predicates the business rule depends on. Incorrect results can mean data
loss, wrong numbers in financial reports and other hard-to-find errors.

# How to use

Anomaly visualizes five common anomalies using a dedicated workload for each anomaly. You can also reproduce
these anomalies manually by executing statements in separate SQL shells in a controlled order, without running
a highly concurrent workload.

See [Building and Running](#building-and-running) for setup instructions and [Workloads](#workloads)
for the individual workloads and their expected outcomes.

In the end, it's about how concurrent transactions interleave, not the rate at which they are executed.

## Further Resources

- https://blog.acolyer.org/2016/02/24/a-critique-of-ansi-sql-isolation-levels/
- https://pmg.csail.mit.edu/papers/adya-phd.pdf
- https://www.microsoft.com/en-us/research/wp-content/uploads/2016/02/tr-95-51.pdf
- http://www.bailis.org/papers/acidrain-sigmod2017.pdf
- http://www.bailis.org/blog/when-is-acid-acid-rarely/
- https://github.com/ept/hermitage
- https://jepsen.io/consistency

# Building and Running

## Prerequisites

### Building

- Java 21+ JDK
    - https://openjdk.org/projects/jdk/21/
    - https://www.oracle.com/java/technologies/downloads/#java21
- Maven 3+ (optional, embedded wrapper available)
    - https://maven.apache.org/

### Running

- Java 21+ JRE
- One of these databases:

| Database    | Expected minimum | Tested                                          | Download                                    |
|-------------|------------------|-------------------------------------------------|---------------------------------------------|
| PostgreSQL  | 17               | 17.11 (default profile)                         | https://www.postgresql.org/download         |
| CockroachDB | 24.1 (24.3 for `repeatable_read`) | 26.4.0 (the version in `compose.yaml`) | https://www.cockroachlabs.com/docs/releases |
| MySQL       | 9.x              | not tested                                      | https://dev.mysql.com/downloads             |
| Oracle      | 23ai Free        | not tested                                      | https://www.oracle.com/database/free        |

The tested versions are the ones the integration tests ran against (see [Testing](#testing)).
The expected minimums are not tested.

## Install the JDK

Ubuntu:

    sudo apt-get install openjdk-21-jdk

MacOS (using sdkman):

    curl -s "https://get.sdkman.io" | bash
    sdk list java
    sdk install java 21.0 (pick version)  

## Database Setup

### PostgreSQL Setup

Install PostgreSQL on MacOS using brew:

    brew install postgresql@17

Starting:

    brew services start postgresql@17

Create the role and database used by the `psql` profile (user `root`, password `root`):

    psql postgres
    $ create role root with login password 'root';
    $ create database anomaly owner root;
    $ quit

Stopping:

    brew services stop postgresql@17

### CockroachDB Setup

#### Docker Setup

With Docker installed (https://www.docker.com/products/docker-desktop), run:

    scripts/docker-up.sh

This starts a single-node CockroachDB on `localhost:26257` (DB console on http://localhost:8080),
creates the `anomaly` and `anomaly_it` databases, and enables the read committed and repeatable read
isolation levels. The single-node cluster needs no license key for local development.

`scripts/docker-down.sh` stops it and keeps the data; `scripts/reset-crdb.sh` deletes the data.

> **Note:** Only one stack can publish port 26257. Stop any other local CockroachDB first.

#### Manual Setup

Skip this section if you are using Docker. See
https://www.cockroachlabs.com/docs/stable/start-a-local-cluster to start a cluster, then create
the databases and enable the isolation levels:

    cockroach sql --insecure --host=localhost --file scripts/cockroach/init.sql

> **Important:** Without the cluster settings in `scripts/cockroach/init.sql`, CockroachDB runs
> `read_committed` and `repeatable_read` transactions as `serializable`, without an error. The
> workloads then show no anomalies, because they never ran at the weaker level.

> **Note:** `repeatable_read` needs CockroachDB 24.3 or later. On 24.1 and 24.2 the setting
> doesn't exist: remove the `repeatable_read_isolation` line from `init.sql`, or the script stops
> with an error. `repeatable_read` commands then run as `serializable`.

### MySQL Setup

Install MySQL on MacOS using brew:

    brew install mysql

Starting:

    brew services start mysql

Create the database:

    mysql -u root
    $ create database anomaly;
    $ quit

Stopping:

    brew services stop mysql

### Oracle Setup

Install Oracle 23 Free on MacOS using brew:

    brew install colima
    brew install docker
    colima start --arch x86_64 --memory 4

Starting:

    docker run -d --name anomaly-oracle -p 1521:1521 -e ORACLE_PASSWORD=root gvenzl/oracle-free

Stopping:

    docker ps -al
    docker stop anomaly-oracle
    docker rm anomaly-oracle

## Building

Maven is used to build the project, bootstrapped by the bundled Maven Wrapper (no Maven install needed).

    ./mvnw clean install

## Running

This command will start the shell from where you can start the different workloads:

    java -jar target/anomaly.jar
    $ help

The default profile is `psql`. Use `--profiles` to pick another database:

| Profile | URL | User / password |
|---|---|---|
| `psql` (default) | `jdbc:postgresql://localhost:5432/anomaly` | `root` / `root` |
| `crdb` | `jdbc:postgresql://localhost:26257/anomaly` | `root` / none |
| `mysql` | `jdbc:mysql://localhost:3306/anomaly` | `root` / none |
| `oracle` | `jdbc:oracle:thin:@//localhost:1521/freepdb1` | `system` / `root` |

For example:

    java -jar target/anomaly.jar --profiles crdb

Or use `./run.sh`, which builds the jar if it's missing and passes all options on, from any directory:

    ./run.sh --profiles crdb

The profile settings are read from `config/application.yml` in the current directory, so start
the jar from the project folder. To connect elsewhere, override the settings with `--url`, `--user`
and `--password`.

> **Warning:** Workloads delete and recreate all rows in the `account` table. Only point them at a
> database you own.

Prints help:

    java -jar target/anomaly.jar --help

# Testing

| Command                        | What it runs                                                                      |
|--------------------------------|-----------------------------------------------------------------------------------|
| `./mvnw clean install`         | Unit tests (tag `unit`), no database needed                                       |
| `./mvnw -Pit verify`           | Unit and integration tests (tag `integration`) against CockroachDB, database `anomaly_it` |
| `scripts/run-matrix.sh`        | The integration tests, then prints the anomaly matrix for CockroachDB             |
| `scripts/run-matrix.sh psql`   | The same against local PostgreSQL (`localhost:5432`, user `root`/`root`, database `anomaly_it`) |

By default, the integration tests run against CockroachDB started using `scripts/docker-up.sh`. They never 
use the `anomaly` database, which belongs to the shell.

The anomaly matrix (`AnomalyMatrixTest`) tests the expected outcomes across workloads,
isolation levels and lock types, with the exceptions noted under [Workloads](#workloads).

- **Anomaly expected:** The anomaly must occur in at least one of five runs. Anomalies need a race,
  so one clean run proves nothing.
- **Anomaly not expected:** No anomaly may be observed with retries disabled, and enough transactions
  must commit for the result to be meaningful. Many countermeasures work by aborting a conflicting
  transaction, so failures are expected.

Each run writes the results table (anomalies, commits, failures, retries, p99 latency per cell)
to `target/anomaly-matrix-<profile>.md`. `IsolationLevelTest` checks that each transaction runs at 
the isolation level it asked for.

| Script                      | Purpose                                                                     |
|-----------------------------|-----------------------------------------------------------------------------|
| `docker-up.sh`              | Starts CockroachDB and runs `cockroach/init.sql` (databases, cluster settings) |
| `docker-down.sh`            | Stops CockroachDB, keeps the data                                           |
| `reset-crdb.sh`             | Deletes the CockroachDB data and starts again (asks first)                  |
| `run-matrix.sh [crdb\|psql]` | Runs the integration tests and prints the anomaly matrix                   |
| `cockroach/init.sql`        | Creates `anomaly` and `anomaly_it`, enables read committed and repeatable read (24.3+) |

# Workloads

The expected outcomes described below are verified by the anomaly matrix (see [Testing](#testing)) on
PostgreSQL 17.11 and CockroachDB 26.4.0, except for `for_share` in P4 and A5b (left out because nearly every
conflict ends in a deadlock) and the rejection of `compare_and_set` in P3. MySQL and Oracle are not tested.

> **Hint:** If you don't observe any anomalies in `read_committed` isolation without locks, try to decrease the 
> account `--selection` and/or increase `--iterations`.
     
Table schema used (CockroachDB version):

```sql
create table if not exists account
(
    id             int            not null default unordered_unique_rowid(),
    type           varchar(32)    not null,
    version        int            not null default 0,
    balance        numeric(19, 2) not null,
    name           varchar(128)   null,
    allow_negative integer        not null default 0,

    primary key (id, type)
);
```

## Non-Repeatable Read (P2)

Also called a _fuzzy read_:

> A non-repeatable read occurs when a transaction reads the same row twice and observes different values because another
> transaction modified the row and committed between the reads.

Fuzzy reads are allowed in RC but prohibited in snapshot isolation (SI) and under serializability.
SI includes PostgreSQL `REPEATABLE READ` and Oracle `SERIALIZABLE`: reads observe a consistent transaction snapshot,
including the transaction's own writes, so a concurrent update committed after the snapshot was established remains
invisible.

```sql
delete from account where 1=1;
insert into account (id, type, balance)
values (1, 'checking', 100.00);

begin; -- t1
set transaction isolation level read committed; -- t1
begin; -- t2
set transaction isolation level read committed; -- t2
SELECT balance FROM account WHERE id = 1 AND type = 'checking'; -- t1 100
UPDATE account SET balance = 50 WHERE id = 1 and type='checking'; -- t2
SELECT balance FROM account WHERE id = 1 AND type = 'checking'; -- t1 100
commit; -- t2
SELECT balance FROM account WHERE id = 1 AND type = 'checking'; -- t1 (50 indicates a non-repeatable read)
commit; -- t1
```

This command should result in P2 anomalies:

    p2 --isolationLevel read_committed

These commands will result in a correct outcome due to locking, optimistic reads, SI or serializability:

    p2 --isolationLevel read_committed --lockType for_share
    p2 --isolationLevel read_committed --lockType for_update
    p2 --isolationLevel read_committed --lockType compare_and_set
    p2 --isolationLevel repeatable_read
    p2 --isolationLevel serializable

- `for_share` and `for_update`: the first read locks the row until commit, so no writer can change it in between.
- `compare_and_set`: writers bump the row version. If a reader sees a different version on a repeated read,
  it rolls back and retries. The fuzzy read is detected and discarded, so expect retries instead.
- `repeatable_read` and `serializable`: the isolation level prevents non-repeatable reads without explicit application
  locking. Concurrent writers may encounter serialization failures (40001) and require retries.

## Phantom Read (P3)

> A phantom read occurs when a transaction repeats a predicate-based query and observes a different set of matching rows
> because another transaction committed a change.

Phantom reads are allowed in RC but prohibited under serializability. ANSI also allows them in `REPEATABLE READ`.
Snapshot isolation (SI) prevents them in practice: PostgreSQL `REPEATABLE READ` reads every query
from the same snapshot, so rows committed after the first read stay invisible.

```sql
delete from account where 1=1;
insert into account (id, type, balance)
values (1, 'a', 100.00),
       (1, 'b', 100.00),
       (1, 'c', 100.00);
begin; -- t1
set transaction isolation level read committed; -- t1
begin; -- t2
set transaction isolation level read committed; -- t2
select * from account where id = 1; -- t1 (3 rows)
select * from account where id = 1; -- t1 (3 rows)
insert into account (id, type, balance) values (1, 'd', 100.00); -- t2
commit; -- t2
select * from account where id = 1; -- t1 (4 rows indicates a phantom read)
commit; -- t1
```

These commands should result in P3 anomalies. Notice that locking the existing rows does not prevent new rows from
matching the predicate:

    p3 --isolationLevel read_committed
    p3 --isolationLevel read_committed --lockType for_update
    p3 --isolationLevel read_committed --lockType for_share

In PostgreSQL, row-level locks cover existing rows rather than the predicate used to select them.
In read committed, each statement uses a new snapshot, so a repeated `SELECT ... FOR UPDATE`
can also return and lock rows inserted since the previous read (verified on PostgreSQL).

MySQL's InnoDB engine uses next-key locking for locking reads under `REPEATABLE READ`, which can
block inserts into a locked range. The commands above don't cover that.

Expect deadlocks with `for_update` and `for_share`. The rows that appear between two reads break the
fixed lock order the workload otherwise follows, so a reader and a deleter can each hold a row the other
needs. The `compare_and_set` lock type is not supported by this workload: validating individual row versions is
insufficient to detect arbitrary changes to the set of rows matching a predicate.

These commands will result in a correct outcome:

    p3 --isolationLevel repeatable_read
    p3 --isolationLevel serializable

## Lost Update (P4)
              
> A lost update happens when one transaction overwrites the changes made by another transaction.

This anomaly is common in systems where concurrent modifications are possible, including financial systems, e-commerce
systems and other applications involving shared resources. It is particularly relevant to the read-modify-write cycle,
where data is read, modified according to a business rule and written back. This pattern is common when using ORM
frameworks.

To visualize P4, this workload concurrently executes the following statements using explicit transactions,
where the accounts are picked at random from the selection (2 by default, see `--contentionLevel`) and
visited in a fixed order to avoid deadlocks:

```sql
BEGIN; -- T1 .. TN 
SELECT balance from account where id=1;
SELECT balance from account where id=2;
UPDATE account set balance=? where id = 1; -- balance @1 + 5
UPDATE account set balance=? where id = 2; -- balance @2 - 5
COMMIT;
```

Each transaction moves money between the accounts, so the total of all accounts must stay the same. 
A lost update can overwrite either a credit or a debit, so the total can end up higher or lower.

Under serializable isolation, conflicting transactions may be aborted with a retryable serialization failure
(SQLSTATE `40001`). Snapshot isolation also prevents this lost update scenario, including PostgreSQL
`REPEATABLE READ`: when two concurrent transactions update the same row, the second one blocks until the
first commits and then fails with a `40001` error.

Under RC, this read-modify-write workload is unsafe without an additional concurrency control mechanism
(configured using `--lockType`), such as:

- Optimistic locking through a CAS operation (version checks and increments)
- Pessimistic `SELECT ... FOR UPDATE` locks at read time

`FOR SHARE` is not a good fit here. It prevents the lost update, but two transactions holding shared locks
on the same account can deadlock when both attempt to upgrade their locks to perform an update. Under
contention, this can result in frequent deadlocks and retries.

For the following manual examples, assume a simplified account schema and initial data:

```sql
create table account (
  id       int            not null,
  balance  numeric(19, 2) not null,
  primary key (id)
);

-- Run between each test
delete from account where 1=1;
insert into account (id, balance) values (1, 100.00), (2,  200.00);
```

CockroachDB "serializable" prevents Lost Update (P4):

```sql
begin; set transaction isolation level serializable; -- T1
begin; set transaction isolation level serializable; -- T2
select * from account where id = 1; -- T1
select * from account where id = 1; -- T2
update account set balance = 11 where id = 1; -- T1
update account set balance = 22 where id = 1; -- T2, BLOCKS on T1
commit; -- T1. T2 now prints out "ERROR: restart transaction: TransactionRetryWithProtoRefreshError: WriteTooOldError"
abort;  -- T2. There's nothing else we can do, this transaction has failed
```

In PostgreSQL, the same steps make T2 fail with `ERROR: could not serialize access due to concurrent update` 
as soon as T1 commits.

CockroachDB "read committed" with SFU also prevents Lost Update (P4):

```sql
begin; set transaction isolation level read committed; -- T1
begin; set transaction isolation level read committed; -- T2
select * from account where id = 1 FOR UPDATE; -- T1
select * from account where id = 1 FOR UPDATE; -- T2, BLOCKS
update account set balance = 11 where id = 1; -- T1
commit; -- T1. This unblocks T2, which reads T1's update (11)
update account set balance = 22 where id = 1; -- T2
commit; -- T2
```

CockroachDB "read committed" without SFU permits Lost Update (P4), which
unless intentional, may cause a `(ノಠ益ಠ)ノ彡┻━┻` reaction later:

```sql
begin; set transaction isolation level read committed; -- T1
begin; set transaction isolation level read committed; -- T2
select * from account where id = 1; -- T1
select * from account where id = 1; -- T2
update account set balance = 11 where id = 1; -- T1
commit; -- T1
update account set balance = 22 where id = 1; -- T2, overwriting T1's update from 100 to 11 which is "lost" !
commit; -- T2 
```

The level of contention can be adjusted by changing the number of concurrent executors or the selection
of account IDs involved in the interleaving. This allows for creating a large number of accounts spanning
many ranges (a CockroachDB term) while concentrating contention on a small subset of accounts.

This should result in P4 anomalies:

    p4 --isolationLevel read_committed

These should result in a correct outcome:

    p4 --isolationLevel read_committed --lockType for_update
    p4 --isolationLevel read_committed --lockType compare_and_set
    p4 --isolationLevel repeatable_read
    p4 --isolationLevel serializable

## Read Skew (A5a)

> Read skew occurs when a transaction reads related data in separate queries and observes an inconsistent combination of
> values because another transaction commits changes between the reads.

In the terms of Berenson et al: `r1[x]...w2[x]...w2[y]...c2...r1[y]...(c1 or a1)`.

In this workload, each account pair starts with `500.00` in both `checking` and `credit`. Concurrent
transactions are either:

- **Writers** that transfer a random amount between the `credit` and `checking` accounts of a pair.
  The committed sum of each pair therefore remains `1000.00`.
- **Readers** that read the two accounts of a pair in separate statements and add them up. A sum
  other than `1000.00` means the reader saw a mix of two committed states.

Under RC without locks, each read statement observes a new snapshot of committed data, so a writer
that commits between the two reads can cause a deviation. Under SI (including PostgreSQL
`REPEATABLE READ`), both reads observe the same transaction snapshot. Serializable isolation also
prevents this inconsistent observation.

Read skew example, starting with `checking=-5.00` and `credit=10.00` (sum `5.00`):

```sql
delete from account where 1=1;
insert into account (id, type, balance)
values (1, 'checking', -5.00),
       (1, 'credit', 10.00);
begin; set transaction isolation level read committed; -- T1
begin; set transaction isolation level read committed; -- T2
select balance from account where id=1 and type='checking'; -- T1. Shows -5.00
update account set balance=balance-5 where id=1 and type='credit'; -- T2
update account set balance=balance+5 where id=1 and type='checking'; -- T2
commit; -- T2
select balance from account where id=1 and type='credit'; -- T1. Shows 5.00, sum 0.00 which is A5a/read skew !!
commit; -- T1
```

Under SI, T1 reads `10.00` instead, giving the correct sum of `5.00`. Serializable isolation also
prevents the inconsistent result, although a transaction may need to be retried depending on the
database implementation.

Ways to avoid read skew in RC:

- **Pessimistic locks** (`--lockType for_update` or `for_share`): the reader locks each account as it
  reads it, so a writer can't change the first account until the reader commits. Readers and writers lock the accounts
  in the same order (credit, then checking), avoiding deadlocks caused by acquiring these account locks in opposite
  orders.
- **Optimistic locks** (`--lockType compare_and_set`): every write bumps the account `version`. After 
  reading both accounts, the reader reads the first account's version again. Writers bump both 
  versions in the same commit, so an unchanged version means both reads saw the same committed 
  state. A changed version rolls back the read and retries it.

This should result in A5a anomalies:

    a5a --isolationLevel read_committed

These should result in a correct outcome:

    a5a --isolationLevel read_committed --lockType compare_and_set
    a5a --isolationLevel read_committed --lockType for_update
    a5a --isolationLevel read_committed --lockType for_share
    a5a --isolationLevel repeatable_read
    a5a --isolationLevel serializable

## Write Skew (A5b)

> Write skew happens when two concurrent transactions read the same data, each makes a decision
> based on what it read, and each then writes to a _different_ row. There is no direct write-write
> conflict, but together the changes break a constraint that spans both rows.

In the terms of Berenson et al: `r1[x]...r2[y]...w1[y]...w2[x]...(c1 and c2 occur)`.

Write skew is prevented under serializability but allowed in RC. It is also allowed under snapshot isolation (SI),
because the two transactions modify different rows and therefore do not create the write-write conflict that would
otherwise prevent both from committing. That includes Oracle `SERIALIZABLE` and PostgreSQL `REPEATABLE READ`.

In this workload, accounts are organized in pairs where the same surrogate ID is shared by a
checking and credit account. The composite primary key is `(id, type)`. The business rule
(invariant) is that individual account balances can be negative or positive as long as their
sum is greater than or equal to zero.

| id | type     | balance     |
|----|----------|-------------|
| 1  | checking | -5.00       |
| 1  | credit   | 10.00       |
| Σ  | -        | +5.00  (ok) | 

Write skew can occur if `T1` and `T2` both read the positive total balance and independently modify 
different rows based on that value.

Preset:

```sql
insert into account (id, type, balance) values(1, 'checking', -5.00);
insert into account (id, type, balance) values(1, 'credit', 10.00);
```

Assume two transactions, `T1` and `T2`:

| T1                                                                                 | T2                                                                                  |
|------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------|
| begin;                                                                             | begin;                                                                              |
| set transaction isolation level read committed;                                    | set transaction isolation level read committed;                                     |
|                                                                                    | select sum(balance) from account where id=1; -- 5.00                                |
| select sum(balance) from account where id=1; -- 5.00                               |                                                                                     |
| update account set balance=balance-5 where id=1 and type='credit';  -- ok sum is 0 |                                                                                     | 
|                                                                                    | update account set balance=balance-5 where id=1 and type='checking'; -- ok sum is 0 | 
| commit; --ok                                                                       |                                                                                     | 
|                                                                                    | commit; -- ok under RC and SI                                                       | 

Both transactions are "correct" in isolation, but since both are allowed to commit, the resulting
total is `-5.00`, violating the invariant. Under serializability, the two transactions cannot
both commit this history: one of them fails with a `40001` error (T1 on CockroachDB, T2 on PostgreSQL).

The workload concurrently executes the following pseudocode, where each account pair starts with 500.00 in both
checking and credit:

```text
BEGIN; 
SELECT sum(balance) total from account where id=?; -- id picked at random from the selection
if (total - amount >= 0) -- app rule check
    -- type picked at random: concurrent transactions may write different rows of the same pair
    UPDATE account set balance=balance-? where id=? and type=?; 
endif
COMMIT;
```

At the end of the run, any pair with a negative total is a breach of the invariant.

In RC, this workload is unsafe without an additional concurrency control mechanism. Two ways to introduce the necessary
conflicts between transactions are:

- **Pessimistic locks** (`--lockType for_update` or `for_share`): 

    Read the rows of the pair with a locking read and sum them in the application. A locking clause can't be put on the
    aggregate itself, but it can go on the rows underneath it. 
     
    For example, in PostgreSQL: `select sum(balance) from (select balance from account where id=1 for update) t;`
    
    With `FOR UPDATE`, the second transaction blocks until the first commits and then reads the new total.
    With `FOR SHARE`, concurrent transactions can acquire shared locks on the same rows and then deadlock when attempting
    to upgrade their locks for the update. The database aborts one of them and it is retried if retries are
    enabled: PostgreSQL with a deadlock error (`40P01`), CockroachDB with a serialization failure (`40001`).
    That keeps the invariant, but frequent deadlocks make this mode expensive under contention. In PostgreSQL,
    deadlock detection is normally deferred until a transaction has waited for `deadlock_timeout`
    (1s by default). CockroachDB detects the deadlock without that wait.

- **Optimistic locks** (`--lockType compare_and_set`): 

    Read the versions of _all_ rows in the pair and bump all of them in the write, guarded by the versions read. 
    Checking only the version of the row being written is not enough: the two transactions write different rows, 
    so each passes its own check:
    
    ```sql
    -- T1 and T2 both read checking v0, credit v0 and sum 5.00, then:
    update account set balance=balance-5, version=version+1 where id=1 and type='credit' and version=0;   -- T1: ok
    update account set balance=balance-5, version=version+1 where id=1 and type='checking' and version=0; -- T2: ok
    -- both commit, sum is -5.00
    ```
    
    The workload instead updates both rows in one statement, applying the balance adjustment to one row and incrementing
    the versions of both:
    
    ```sql
    update account set balance = balance + case when type=? then ? else 0 end, version = version + 1
    where id=? and ((type='checking' and version=?) or (type='credit' and version=?));
    -- expect 2 rows, otherwise the transaction is rolled back and retried
    ```

This command should result in A5b anomalies:

    a5b --isolationLevel read_committed

These commands should result in a correct outcome:

    a5b --isolationLevel read_committed --lockType for_update
    a5b --isolationLevel read_committed --lockType for_share
    a5b --isolationLevel read_committed --lockType compare_and_set
    a5b --isolationLevel serializable

Under SI, the same-row conflicts are caught but write skew on different rows is not. On PostgreSQL and
CockroachDB this command can therefore also result in A5b anomalies:

    a5b --isolationLevel repeatable_read

> **Hint:** The race window is small, and each pair can only race until its balance runs out. With
> `--selection 10` and 16 workers, PostgreSQL `repeatable_read` showed no anomaly in 4 runs; with
> `--selection 50` and 32 workers it did in 3 of 4. The anomaly matrix uses `--selection 50`,
> `--workers 32` and `--iterations 3000`. A single run without anomalies doesn't prove that a setting
> prevents them: use more pairs and workers, and repeat the run.

# Terms of Use

See [MIT](LICENSE.txt) for terms and conditions.
