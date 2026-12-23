package se.cloudneutral.anomaly.workload;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import se.cloudneutral.anomaly.model.Account;
import se.cloudneutral.anomaly.model.AccountType;
import se.cloudneutral.anomaly.model.LockType;
import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.AccountRepository;
import se.cloudneutral.anomaly.transaction.TransactionWrapper;
import se.cloudneutral.anomaly.util.AnsiConsole;
import se.cloudneutral.anomaly.util.AsciiArt;
import static se.cloudneutral.anomaly.util.RandomData.selectRandom;

@WorkloadTitle("A5B write skew anomaly")
public class WriteSkew extends AbstractAnomalyWorkload {
    private List<Account> accountSelection;

    private final AtomicInteger accept = new AtomicInteger();

    private final AtomicInteger reject = new AtomicInteger();

    public WriteSkew(AccountRepository accountRepository, Settings settings) {
        super(accountRepository, settings);
    }

    @Override
    public void prepare(AnsiConsole console) {
        accountSelection = accountRepository.findAccounts(settings.getSelection(), settings.isRandomSelection());
        if (accountSelection.isEmpty()) {
            throw new InitializationException("No accounts found!");
        }

        console.green("Account selection: %s".formatted(accountSelection.size()));
    }

    @Override
    public List<Duration> execute(TransactionWrapper transactionWrapper) {
        final ThreadLocalRandom random = ThreadLocalRandom.current();

        final List<Duration> durations = new ArrayList<>();

        final Long id = selectRandom(accountSelection).getId().getId();
        // Skew point: concurrent transactions on the same tuple may pick different rows to write
        final AccountType type = random.nextBoolean() ? AccountType.credit : AccountType.checking;
        final BigDecimal amount = BigDecimal.valueOf(random.nextDouble(1, 50))
                .setScale(2, RoundingMode.HALF_UP);

        Boolean accepted = transactionWrapper.execute(status -> {
            // Invariant: the sum of the tuple balances must stay >= 0
            final BigDecimal totalBalance;
            final List<Account> tuple;

            if (settings.getLockType() == LockType.none) {
                tuple = List.of();
                totalBalance = accountRepository.totalAccountBalance(id);
            } else {
                // Read the rows (locked for FOR UPDATE / FOR SHARE, with versions for CAS)
                // and sum them in the app, since a locking clause can't be combined with an aggregate
                tuple = accountRepository.findAccountTuplesById(id, settings.getLockType());
                totalBalance = tuple.stream()
                        .map(Account::getBalance)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
            }

            if (totalBalance.subtract(amount).compareTo(BigDecimal.ZERO) < 0) {
                return false;
            }

            if (settings.isOptimisticLocking()) {
                accountRepository.addBalanceCAS(tuple, type, amount.negate());
            } else {
                accountRepository.addBalance(id, type, amount.negate());
            }
            return true;
        }, durations::addAll);

        // Count outcomes after commit so that retried attempts are not counted twice
        if (Boolean.TRUE.equals(accepted)) {
            accept.incrementAndGet();
        } else {
            reject.incrementAndGet();
        }

        return durations;
    }

    @Override
    public Verification verify(AnsiConsole console) {
        console.green("Updates Accepted: %d".formatted(accept.get()));
        console.green("Updates Rejected: %d".formatted(reject.get()));

        AtomicInteger negativeAccounts = new AtomicInteger();
        AtomicReference<BigDecimal> total = new AtomicReference<>(BigDecimal.ZERO);

        accountRepository.findNegativeBalances(pair -> {
            console.red("Negative balance for account tuple id: %s (%,f)"
                    .formatted(pair.getFirst(), pair.getSecond()));
            negativeAccounts.incrementAndGet();
            total.set(total.get().add(pair.getSecond()));
        });

        if (negativeAccounts.get() > 0) {
            console.red("You have %d account tuples with a negative total balance! %s"
                    .formatted(negativeAccounts.get(), AsciiArt.flipTableRoughly()));
            console.red("You just lost %s and may want to reconsider your isolation level!! (or use locking) %s"
                    .formatted(total.get(), AsciiArt.flipTableRoughly()));
            return new Verification(negativeAccounts.get(), "%d account tuples with a negative total (%s)"
                    .formatted(negativeAccounts.get(), total.get()));
        }
        console.green("You are good! %s".formatted(AsciiArt.happy()));
        console.green("To observe anomalies, try read-committed without "
                      + "locking and narrow account selection");
        return Verification.consistent("No negative account tuples (%d accepted, %d rejected)"
                .formatted(accept.get(), reject.get()));
    }
}
