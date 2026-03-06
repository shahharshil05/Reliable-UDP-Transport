# Reliable Data Transfer (RDT) Protocol Implementation

A custom Java-based implementation of the Go-Back-N (GBN) protocol over UDP, designed to ensure 100% data integrity in lossy network environments.

## Key Features
- **Sliding Window:** Implemented GBN logic with configurable window sizes (N=20, 40, 80).
- **Reliability:** Custom timer management and retransmission logic to handle 500ms timeouts.
- **Out-of-Order Handling:** Receiver-side buffering to reassemble packets permuted by network jitter.
- **Chaos Testing:** Validated using a Chaos Engine to simulate packet loss and out-of-order delivery.

## Performance Analysis (1MB File)
| Protocol | RN=0 (No Loss) | RN=5 (High Loss) |
| :--- | :---: | :---: |
| Stop-and-Wait | 0.62s | 16.38s |
| Go-Back-N (N=80) | 0.18s | 0.15s |

*Note: GBN performance remains consistent due to cumulative acknowledgments masking individual packet loss.*

## How to Run
1. Start Receiver: `java Receiver <IP> <Port1> <Port2> <OutputFile> <RN>`
2. Start Sender: `java Sender <IP> <Port2> <Port1> <InputFile> <Timeout> <N>`