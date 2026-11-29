# Fleet qualification plan

Begin only after a premium backend passes actual boot, isolation and lifecycle acceptance. Keep full-VM and shared-kernel lanes separately identified throughout. Select a reviewed node image, backend digest, firmware, owner-authorized test tenancy and cost source before the first run.

Start with one interactive session and measure boot, display latency, stable storage, stop/recovery, memory, storage space and peak temperature. Repeat at increasing authorized concurrency for the same workload. Use separate tenant test fixtures and distinct persistent volumes. Check that one tenant's input, captures, credentials and data remain inaccessible to the other. Confirm teardown clears session authority and retains only the authorized data. Stop if data isolation, host health or an owner-specified spending limit fails.

Record each measured resource and the exact workload, node, image, sessions and price or power interval that produced it. Report cost per successful active session hour with idle allocation and storage expenses listed separately. Track failure rates, rollback and tenant-isolation results alongside cost. Keep both acceptance and guest execution `NOT_RUN` until the lab measures them.
