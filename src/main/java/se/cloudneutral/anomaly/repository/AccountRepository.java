package se.cloudneutral.anomaly.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

import org.springframework.data.util.Pair;

import se.cloudneutral.anomaly.model.Account;
import se.cloudneutral.anomaly.model.AccountType;
import se.cloudneutral.anomaly.model.LockType;

public interface AccountRepository {
    void createAccount(Account account);

    /**
     * Delete the accounts of a tuple that are not checking or credit accounts
     * (rows added by a workload).
     *
     * @return number of deleted rows
     */
    int deleteAddedAccounts(Long id);

    List<Account> findAccounts(int limit, boolean random);

    Account findAccountById(Account.Id id, LockType lock);

    List<Account> findAccountTuplesById(Long id, LockType lock);

    void updateBalance(Account account);

    void updateBalanceCAS(Account account);

    void addBalance(Long id,
                    AccountType type,
                    BigDecimal amount);

    /**
     * Add amount to the balance in a single statement and bump the version.
     */
    void addBalance(Account.Id id,
                    BigDecimal amount);

    /**
     * Add amount to the account of the given type in a tuple (accounts sharing the same id),
     * guarded by a version check on every account in the tuple.
     *
     * @throws org.springframework.dao.OptimisticLockingFailureException if any version changed
     */
    void addBalanceCAS(List<Account> tuple,
                       AccountType type,
                       BigDecimal amount);

    BigDecimal totalAccountBalance(Long id);

    void findNegativeBalances(Consumer<Pair<Long, BigDecimal>> consumer);

    BigDecimal sumTotalBalance();
}
