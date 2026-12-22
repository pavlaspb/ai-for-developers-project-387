# mise interleaves output from multiple tasks. Only a failed command reaches
# this classifier. Strip colours for matching, without editing the original log.
{
    gsub(/\033\[[0-9;]*m/, "")
    task = match($0, /^\[[a-z][a-z0-9:_-]*\]/) ? substr($0, 1, RLENGTH) : ""
}

# Explicit diagnostics take precedence over download retries in any task.
/Tests run: [0-9]+, Failures: [1-9]/ { failed = 1 }
/Tests run: [0-9]+, Failures: [0-9]+, Errors: [1-9]/ { failed = 1 }
/(Test Files|Tests)[[:space:]]+[1-9][0-9]*[[:space:]]+failed/ { failed = 1 }
/(^|[[:space:]])FAIL[[:space:]]/ { failed = 1 }
/error TS[0-9]+:|COMPILATION ERROR|Compilation failure/ { failed = 1 }
/\.java:[0-9]+: error:/ { failed = 1 }
/\.[cm]?[jt]sx?:[0-9]+:[0-9]+: (error|warning)(:| )/ { failed = 1 }
/Found [0-9]+ warnings? and [1-9][0-9]* errors?/ { failed = 1 }
# oxlint runs with --deny-warnings.
/Found [1-9][0-9]* warnings? and [0-9]+ errors?/ { failed = 1 }

/wget: Failed to fetch https?:\/\/|Could not transfer artifact / { network[task] = 1 }
/npm (ERR!|error) code (EAI_AGAIN|ENOTFOUND|ECONNRESET|ETIMEDOUT)/ { network[task] = 1 }
/curl: \((6|7|28)\)/ { network[task] = 1 }
/[Rr]etry succeeded|BUILD SUCCESS|added [0-9]+ packages? in / { delete network[task] }

# The aggregate [check] error does not identify which child failed.
task != "" && task != "[check]" && /ERROR task failed/ {
    stopped[task] = 1
    has_stop = 1
}

END {
    for (key in network) {
        if (!has_stop || key in stopped) infra = 1
    }
    print (infra && !failed) ? "infra" : "agent_failed"
}
