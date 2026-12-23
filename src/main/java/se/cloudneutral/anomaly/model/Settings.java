package se.cloudneutral.anomaly.model;

public class Settings {
    private LockType lockType = LockType.none;

    private IsolationLevel isolationLevel = IsolationLevel.serializable;

    private int contentionLevel = 2;

    private boolean retryJitter;

    private boolean randomSelection = true;

    private boolean skipCreate;

    private boolean skipInit;

    private boolean skipRetry;

    private int numAccounts = 50_000;

    private int selection = 500;

    private int iterations = 1_000;

    private double readWriteRatio = .9;

    private int workers;

    public int getContentionLevel() {
        return contentionLevel;
    }

    public Settings setContentionLevel(int contentionLevel) {
        this.contentionLevel = contentionLevel;
        return this;
    }

    public IsolationLevel getIsolationLevel() {
        return isolationLevel;
    }

    public Settings setIsolationLevel(IsolationLevel isolationLevel) {
        this.isolationLevel = isolationLevel;
        return this;
    }

    public int getIterations() {
        return iterations;
    }

    public Settings setIterations(int iterations) {
        this.iterations = iterations;
        return this;
    }

    public LockType getLockType() {
        return lockType;
    }

    public Settings setLockType(LockType lockType) {
        this.lockType = lockType;
        return this;
    }

    public int getNumAccounts() {
        return numAccounts;
    }

    public Settings setNumAccounts(int numAccounts) {
        this.numAccounts = numAccounts;
        return this;
    }

    public boolean isRandomSelection() {
        return randomSelection;
    }

    public Settings setRandomSelection(boolean randomSelection) {
        this.randomSelection = randomSelection;
        return this;
    }

    public double getReadWriteRatio() {
        return readWriteRatio;
    }

    public Settings setReadWriteRatio(double readWriteRatio) {
        this.readWriteRatio = readWriteRatio;
        return this;
    }

    public boolean isRetryJitter() {
        return retryJitter;
    }

    public Settings setRetryJitter(boolean retryJitter) {
        this.retryJitter = retryJitter;
        return this;
    }

    public int getSelection() {
        return selection;
    }

    public Settings setSelection(int selection) {
        this.selection = selection;
        return this;
    }

    public boolean isSkipCreate() {
        return skipCreate;
    }

    public Settings setSkipCreate(boolean skipCreate) {
        this.skipCreate = skipCreate;
        return this;
    }

    public boolean isSkipInit() {
        return skipInit;
    }

    public Settings setSkipInit(boolean skipInit) {
        this.skipInit = skipInit;
        return this;
    }

    public boolean isSkipRetry() {
        return skipRetry;
    }

    public Settings setSkipRetry(boolean skipRetry) {
        this.skipRetry = skipRetry;
        return this;
    }

    public int getWorkers() {
        return workers > 0 ? workers : Runtime.getRuntime().availableProcessors();
    }

    public Settings setWorkers(int workers) {
        this.workers = workers;
        return this;
    }

    public boolean isOptimisticLocking() {
        return LockType.compare_and_set.equals(lockType);
    }
}
