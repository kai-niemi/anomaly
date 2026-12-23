package se.cloudneutral.anomaly.workload;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.data.util.Pair;

import se.cloudneutral.anomaly.model.Account;
import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.AccountRepository;
import se.cloudneutral.anomaly.transaction.TransactionWrapper;
import se.cloudneutral.anomaly.util.AnsiConsole;
import se.cloudneutral.anomaly.util.AsciiArt;
import static se.cloudneutral.anomaly.util.RandomData.selectRandomUnique;

@WorkloadTitle("P4 lost update anomaly")
public class LostUpdate extends AbstractAnomalyWorkload {
    private transient List<Account> accountSelection;

    private transient BigDecimal initialBalance;

    public LostUpdate(AccountRepository accountRepository, Settings settings) {
        super(accountRepository, settings);
    }

    @Override
    public void prepare(AnsiConsole console) {
        initialBalance = accountRepository.sumTotalBalance();

        accountSelection = accountRepository.findAccounts(settings.getSelection(), settings.isRandomSelection());
        if (accountSelection.isEmpty()) {
            throw new InitializationException("No accounts found!");
        }

        console.green("Initial balance: %s".formatted(initialBalance));
        console.green("Account selection: %s".formatted(accountSelection.size()));
    }

    @Override
    public List<Duration> execute(TransactionWrapper transactionWrapper) {
        // Visit accounts in a fixed order (id, type) so that concurrent transactions lock rows
        // in the same order, which avoids deadlocks
        final List<Account> accounts = new ArrayList<>(
                selectRandomUnique(accountSelection, settings.getContentionLevel()));
        accounts.sort(Comparator.comparing((Account a) -> a.getId().getId())
                .thenComparing(a -> a.getId().getType()));

        // Random amounts for all legs but the last, which balances the others to a zero sum
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final List<Pair<Account, BigDecimal>> legs = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;

        for (int i = 0; i < accounts.size(); i++) {
            BigDecimal amount;
            if (i < accounts.size() - 1) {
                amount = BigDecimal.valueOf(random.nextDouble(1, 10))
                        .setScale(2, RoundingMode.HALF_UP);
                if (random.nextBoolean()) {
                    amount = amount.negate();
                }
                sum = sum.add(amount);
            } else {
                amount = sum.negate();
            }
            legs.add(Pair.of(accounts.get(i), amount));
        }

        final List<Duration> durations = new ArrayList<>();

        transactionWrapper.execute(status -> {
            BigDecimal checksum = BigDecimal.ZERO;

            for (Pair<Account, BigDecimal> leg : legs) {
                Account account = accountRepository.findAccountById(leg.getFirst().getId(), settings.getLockType());

                if (settings.isOptimisticLocking()) {
                    accountRepository.updateBalanceCAS(account.addBalance(leg.getSecond()));
                } else {
                    accountRepository.updateBalance(account.addBalance(leg.getSecond()));
                }

                checksum = checksum.add(leg.getSecond());
            }

            if (checksum.compareTo(BigDecimal.ZERO) != 0) {
                throw new IllegalStateException(
                        "Sum of account legs must equal 0 (got " + checksum.toPlainString() + ")"
                );
            }

            return null;
        }, durations::addAll);

        return durations;
    }

    @Override
    public Verification verify(AnsiConsole console) {
        BigDecimal finalBalance = accountRepository.sumTotalBalance();

        console.green("Initial total balance: %s".formatted(initialBalance));
        console.green("Final total balance: %s".formatted(finalBalance));

        if (initialBalance.compareTo(finalBalance) != 0) {
            // A lost update can overwrite a debit or a credit, so the total can move either way
            console.red("%s != %s %s"
                    .formatted(initialBalance, finalBalance, AsciiArt.flipTableRoughly()));
            console.red(("Total balance changed by %s due to lost updates! You may want to reconsider "
                         + "your isolation level (or use locking)")
                    .formatted(finalBalance.subtract(initialBalance).toPlainString()));
            return new Verification(1, "Total balance changed by %s"
                    .formatted(finalBalance.subtract(initialBalance).toPlainString()));
        }
        console.green("You are good! %s".formatted(AsciiArt.happy()));
        console.green("To observe anomalies, try read-committed without locking");
        return Verification.consistent("Total balance unchanged: %s".formatted(finalBalance));
    }
}
