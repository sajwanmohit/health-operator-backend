package com.k8s.healthoperator.domain.model;

public enum PodStatus {
    RUNNING,
    PENDING,
    SUCCEEDED,
    FAILED,
    UNKNOWN,
    CRASH_LOOP_BACK_OFF,
    OOM_KILLED,
    IMAGE_PULL_ERROR,
    NODE_LOST,
    EVICTED,
    QUARANTINED,
    TERMINATING
}
