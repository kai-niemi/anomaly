package se.cloudneutral.anomaly.model;

public enum LockType {
    none {
        @Override
        public String alias() {
            return "NA";
        }
    },
    for_update {
        @Override
        public String alias() {
            return "FU";
        }
    },
    for_share {
        @Override
        public String alias() {
            return "FS";
        }
    },
    compare_and_set {
        @Override
        public String alias() {
            return "CAS";
        }
    };

    public abstract String alias();
}
