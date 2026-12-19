"""Referral status rules, kept in step with the phones' ReferralFlow.

DELIVERED/ACKNOWLEDGED mean "the ANM's phone has it"; only REVIEWED is a clinical review, and none of them says the
patient arrived. On the cloud path a referral that reached the server is TRANSFERRING (in transit); it becomes
DELIVERED when the receiving phone confirms it pulled it.
"""
from __future__ import annotations

RANK = {"FAILED": 0, "PENDING_TRANSFER": 1, "TRANSFERRING": 2, "DELIVERED": 3, "ACKNOWLEDGED": 4, "REVIEWED": 5}


class TransitionError(Exception):
    pass


def merge_status(a: str, b: str) -> str:
    """Two copies of one referral (one came by Wi-Fi, one by the cloud) never go backwards: the furthest status wins."""
    return a if RANK[a] >= RANK[b] else b


def plan_transition(current: str, target: str) -> list[str]:
    """The statuses to record, in order, to get from `current` to `target`. Empty means it is already there or beyond."""
    if current not in RANK or target not in RANK:
        raise TransitionError(f"unknown status {current} -> {target}")
    if RANK[target] <= RANK[current]:
        return []
    early = current in ("PENDING_TRANSFER", "TRANSFERRING", "FAILED")
    if target == "DELIVERED":
        return ["DELIVERED"]
    if target == "ACKNOWLEDGED":
        # Acknowledging proves the phone had it, so a missed delivery receipt is filled in rather than refused.
        return ["DELIVERED", "ACKNOWLEDGED"] if early else ["ACKNOWLEDGED"]
    if target == "REVIEWED":
        if current == "ACKNOWLEDGED":
            return ["REVIEWED"]
        raise TransitionError("acknowledge the referral before reviewing it")
    raise TransitionError(f"{current} -> {target} is not allowed")
