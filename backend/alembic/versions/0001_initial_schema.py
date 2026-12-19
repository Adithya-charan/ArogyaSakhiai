"""initial schema: organisations, workers, devices, enrolment codes, households, members, referrals (+ history),
household update notes, sync conflicts, emergencies, the operation ledger and the change log.

Revision ID: 0001
Revises: 
Create Date: 2026-12-18 13:41:05.571691
"""
from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = '0001'
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table('organisations',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('code', sa.String(length=40), nullable=False),
    sa.Column('name', sa.String(length=200), nullable=False),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('updated_at', sa.DateTime(timezone=True), nullable=False),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_organisations')),
    sa.UniqueConstraint('code', name=op.f('uq_organisations_code'))
    )
    op.create_table('change_log',
    sa.Column('seq', sa.BigInteger().with_variant(sa.Integer(), 'sqlite'), autoincrement=True, nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('entity_type', sa.String(length=24), nullable=False),
    sa.Column('entity_id', sa.String(length=64), nullable=False),
    sa.Column('revision', sa.Integer(), nullable=False),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_change_log_org_id_organisations')),
    sa.PrimaryKeyConstraint('seq', name=op.f('pk_change_log'))
    )
    op.create_index('ix_change_log_org_seq', 'change_log', ['org_id', 'seq'], unique=False)
    op.create_table('enrolment_codes',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('worker_code', sa.String(length=40), nullable=False),
    sa.Column('role', sa.String(length=8), nullable=False),
    sa.Column('display_name', sa.String(length=120), nullable=True),
    sa.Column('code_hash', sa.String(length=64), nullable=False),
    sa.Column('expires_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('used_at', sa.DateTime(timezone=True), nullable=True),
    sa.Column('used_by_device_id', sa.String(length=64), nullable=True),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.CheckConstraint("role in ('ASHA','ANM')", name=op.f('ck_enrolment_codes_role_valid')),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_enrolment_codes_org_id_organisations')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_enrolment_codes')),
    sa.UniqueConstraint('code_hash', name=op.f('uq_enrolment_codes_code_hash'))
    )
    op.create_table('workers',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('worker_code', sa.String(length=40), nullable=False),
    sa.Column('role', sa.String(length=8), nullable=False),
    sa.Column('display_name', sa.String(length=120), nullable=True),
    sa.Column('status', sa.String(length=10), nullable=False),
    sa.Column('revision', sa.Integer(), nullable=False),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('updated_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('deleted_at', sa.DateTime(timezone=True), nullable=True),
    sa.CheckConstraint("role in ('ASHA','ANM')", name=op.f('ck_workers_role_valid')),
    sa.CheckConstraint("status in ('ACTIVE','DISABLED')", name=op.f('ck_workers_status_valid')),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_workers_org_id_organisations')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_workers')),
    sa.UniqueConstraint('org_id', 'worker_code', name='uq_workers_org_worker_code')
    )
    op.create_table('devices',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('worker_id', sa.Uuid(), nullable=False),
    sa.Column('device_id', sa.String(length=64), nullable=False),
    sa.Column('public_key_hex', sa.Text(), nullable=False),
    sa.Column('enrolled_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('last_seen_at', sa.DateTime(timezone=True), nullable=True),
    sa.Column('revoked_at', sa.DateTime(timezone=True), nullable=True),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('updated_at', sa.DateTime(timezone=True), nullable=False),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_devices_org_id_organisations')),
    sa.ForeignKeyConstraint(['worker_id'], ['workers.id'], name=op.f('fk_devices_worker_id_workers')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_devices')),
    sa.UniqueConstraint('device_id', name=op.f('uq_devices_device_id'))
    )
    op.create_index(op.f('ix_devices_worker_id'), 'devices', ['worker_id'], unique=False)
    op.create_table('emergency_events',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('local_id', sa.String(length=64), nullable=False),
    sa.Column('worker_id', sa.Uuid(), nullable=False),
    sa.Column('household_ref', sa.String(length=64), nullable=True),
    sa.Column('section_ids', sa.JSON().with_variant(postgresql.JSONB(astext_type=sa.Text()), 'postgresql'), nullable=False),
    sa.Column('trigger', sa.String(length=24), nullable=False),
    sa.Column('language', sa.String(length=8), nullable=True),
    sa.Column('status', sa.String(length=16), nullable=False),
    sa.Column('occurred_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('revision', sa.Integer(), nullable=False),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('updated_at', sa.DateTime(timezone=True), nullable=False),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_emergency_events_org_id_organisations')),
    sa.ForeignKeyConstraint(['worker_id'], ['workers.id'], name=op.f('fk_emergency_events_worker_id_workers')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_emergency_events')),
    sa.UniqueConstraint('org_id', 'local_id', name='uq_emergency_events_org_local_id')
    )
    op.create_index('ix_emergency_events_org_time', 'emergency_events', ['org_id', 'occurred_at'], unique=False)
    op.create_table('household_updates',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('local_id', sa.String(length=64), nullable=False),
    sa.Column('entity_id', sa.String(length=64), nullable=False),
    sa.Column('sender_worker_id', sa.Uuid(), nullable=False),
    sa.Column('revision', sa.Integer(), nullable=False),
    sa.Column('base_revision', sa.Integer(), nullable=False),
    sa.Column('kind', sa.String(length=40), nullable=False),
    sa.Column('data', sa.String(length=400), nullable=False),
    sa.Column('provenance', sa.String(length=40), nullable=False),
    sa.Column('validation_status', sa.String(length=12), nullable=False),
    sa.Column('occurred_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.CheckConstraint("validation_status in ('APPLIED','CONFLICT','SUPERSEDED','RESOLVED')", name=op.f('ck_household_updates_validation_valid')),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_household_updates_org_id_organisations')),
    sa.ForeignKeyConstraint(['sender_worker_id'], ['workers.id'], name=op.f('fk_household_updates_sender_worker_id_workers')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_household_updates')),
    sa.UniqueConstraint('org_id', 'local_id', name='uq_household_updates_org_local_id')
    )
    op.create_index('ix_household_updates_entity', 'household_updates', ['org_id', 'entity_id', 'revision'], unique=False)
    op.create_table('households',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('local_id', sa.String(length=64), nullable=False),
    sa.Column('owner_worker_id', sa.Uuid(), nullable=False),
    sa.Column('head_name', sa.String(length=200), nullable=False),
    sa.Column('hamlet_or_ward', sa.String(length=200), nullable=False),
    sa.Column('landmark', sa.String(length=200), nullable=False),
    sa.Column('risk_level', sa.String(length=20), nullable=False),
    sa.Column('has_pregnant_member', sa.Boolean(), nullable=False),
    sa.Column('has_infant_member', sa.Boolean(), nullable=False),
    sa.Column('total_members', sa.Integer(), nullable=False),
    sa.Column('last_visited_at', sa.DateTime(timezone=True), nullable=True),
    sa.Column('notes', sa.Text(), nullable=False),
    sa.Column('is_synthetic', sa.Boolean(), nullable=False),
    sa.Column('revision', sa.Integer(), nullable=False),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('updated_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('deleted_at', sa.DateTime(timezone=True), nullable=True),
    sa.CheckConstraint('is_synthetic', name=op.f('ck_households_synthetic_only')),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_households_org_id_organisations')),
    sa.ForeignKeyConstraint(['owner_worker_id'], ['workers.id'], name=op.f('fk_households_owner_worker_id_workers')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_households')),
    sa.UniqueConstraint('org_id', 'local_id', name='uq_households_org_local_id')
    )
    op.create_index('ix_households_org_updated', 'households', ['org_id', 'updated_at'], unique=False)
    op.create_table('referrals',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('local_id', sa.String(length=64), nullable=False),
    sa.Column('member_ref', sa.String(length=64), nullable=False),
    sa.Column('reason', sa.String(length=400), nullable=False),
    sa.Column('protocol_section', sa.String(length=40), nullable=True),
    sa.Column('urgent', sa.Boolean(), nullable=False),
    sa.Column('creator_worker_id', sa.Uuid(), nullable=False),
    sa.Column('recipient_worker_id', sa.Uuid(), nullable=False),
    sa.Column('status', sa.String(length=20), nullable=False),
    sa.Column('revision', sa.Integer(), nullable=False),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('updated_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('deleted_at', sa.DateTime(timezone=True), nullable=True),
    sa.CheckConstraint("status in ('PENDING_TRANSFER','TRANSFERRING','DELIVERED','ACKNOWLEDGED','REVIEWED','FAILED')", name=op.f('ck_referrals_status_valid')),
    sa.ForeignKeyConstraint(['creator_worker_id'], ['workers.id'], name=op.f('fk_referrals_creator_worker_id_workers')),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_referrals_org_id_organisations')),
    sa.ForeignKeyConstraint(['recipient_worker_id'], ['workers.id'], name=op.f('fk_referrals_recipient_worker_id_workers')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_referrals')),
    sa.UniqueConstraint('org_id', 'local_id', name='uq_referrals_org_local_id')
    )
    op.create_index('ix_referrals_creator', 'referrals', ['org_id', 'creator_worker_id'], unique=False)
    op.create_index('ix_referrals_recipient_status', 'referrals', ['org_id', 'recipient_worker_id', 'status'], unique=False)
    op.create_table('sync_conflicts',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('local_id', sa.String(length=64), nullable=False),
    sa.Column('entity_type', sa.String(length=24), nullable=False),
    sa.Column('entity_id', sa.String(length=64), nullable=False),
    sa.Column('versions', sa.JSON().with_variant(postgresql.JSONB(astext_type=sa.Text()), 'postgresql'), nullable=False),
    sa.Column('resolved', sa.Boolean(), nullable=False),
    sa.Column('resolved_by_worker_id', sa.Uuid(), nullable=True),
    sa.Column('chosen_version_id', sa.String(length=64), nullable=True),
    sa.Column('detected_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('resolved_at', sa.DateTime(timezone=True), nullable=True),
    sa.Column('revision', sa.Integer(), nullable=False),
    sa.Column('updated_at', sa.DateTime(timezone=True), nullable=False),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_sync_conflicts_org_id_organisations')),
    sa.ForeignKeyConstraint(['resolved_by_worker_id'], ['workers.id'], name=op.f('fk_sync_conflicts_resolved_by_worker_id_workers')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_sync_conflicts')),
    sa.UniqueConstraint('org_id', 'local_id', name='uq_sync_conflicts_org_local_id')
    )
    op.create_index('ix_sync_conflicts_entity', 'sync_conflicts', ['org_id', 'entity_type', 'entity_id'], unique=False)
    op.create_table('sync_operations',
    sa.Column('op_id', sa.String(length=64), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('worker_id', sa.Uuid(), nullable=False),
    sa.Column('device_id', sa.String(length=64), nullable=False),
    sa.Column('entity_type', sa.String(length=24), nullable=False),
    sa.Column('entity_id', sa.String(length=64), nullable=False),
    sa.Column('base_revision', sa.Integer(), nullable=True),
    sa.Column('payload_hash', sa.String(length=64), nullable=False),
    sa.Column('status', sa.String(length=12), nullable=False),
    sa.Column('result_revision', sa.Integer(), nullable=True),
    sa.Column('conflict_id', sa.String(length=64), nullable=True),
    sa.Column('message', sa.String(length=300), nullable=True),
    sa.Column('received_at', sa.DateTime(timezone=True), nullable=False),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_sync_operations_org_id_organisations')),
    sa.ForeignKeyConstraint(['worker_id'], ['workers.id'], name=op.f('fk_sync_operations_worker_id_workers')),
    sa.PrimaryKeyConstraint('op_id', name=op.f('pk_sync_operations'))
    )
    op.create_index('ix_sync_operations_org_received', 'sync_operations', ['org_id', 'received_at'], unique=False)
    op.create_table('household_members',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('household_id', sa.Uuid(), nullable=False),
    sa.Column('local_id', sa.String(length=64), nullable=False),
    sa.Column('household_local_id', sa.String(length=64), nullable=False),
    sa.Column('owner_worker_id', sa.Uuid(), nullable=False),
    sa.Column('full_name', sa.String(length=200), nullable=False),
    sa.Column('age_years', sa.Integer(), nullable=False),
    sa.Column('age_months', sa.Integer(), nullable=False),
    sa.Column('gender', sa.String(length=20), nullable=False),
    sa.Column('relationship_to_head', sa.String(length=80), nullable=False),
    sa.Column('clinical_tag', sa.String(length=40), nullable=False),
    sa.Column('next_due_label', sa.String(length=200), nullable=False),
    sa.Column('notes', sa.Text(), nullable=False),
    sa.Column('blood_group', sa.String(length=10), nullable=False),
    sa.Column('chronic_conditions', sa.Text(), nullable=False),
    sa.Column('allergies', sa.Text(), nullable=False),
    sa.Column('maternal_gestational_info', sa.Text(), nullable=False),
    sa.Column('immunisation_history', sa.Text(), nullable=False),
    sa.Column('last_vitals_summary', sa.Text(), nullable=False),
    sa.Column('revision', sa.Integer(), nullable=False),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('updated_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('deleted_at', sa.DateTime(timezone=True), nullable=True),
    sa.ForeignKeyConstraint(['household_id'], ['households.id'], name=op.f('fk_household_members_household_id_households')),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_household_members_org_id_organisations')),
    sa.ForeignKeyConstraint(['owner_worker_id'], ['workers.id'], name=op.f('fk_household_members_owner_worker_id_workers')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_household_members')),
    sa.UniqueConstraint('org_id', 'local_id', name='uq_household_members_org_local_id')
    )
    op.create_index(op.f('ix_household_members_household_id'), 'household_members', ['household_id'], unique=False)
    op.create_table('referral_events',
    sa.Column('id', sa.Uuid(), nullable=False),
    sa.Column('org_id', sa.Uuid(), nullable=False),
    sa.Column('referral_id', sa.Uuid(), nullable=False),
    sa.Column('local_event_id', sa.String(length=64), nullable=True),
    sa.Column('kind', sa.String(length=16), nullable=False),
    sa.Column('status', sa.String(length=20), nullable=True),
    sa.Column('action', sa.String(length=24), nullable=True),
    sa.Column('actor_worker_id', sa.Uuid(), nullable=False),
    sa.Column('occurred_at', sa.DateTime(timezone=True), nullable=False),
    sa.Column('op_id', sa.String(length=64), nullable=True),
    sa.Column('created_at', sa.DateTime(timezone=True), nullable=False),
    sa.ForeignKeyConstraint(['actor_worker_id'], ['workers.id'], name=op.f('fk_referral_events_actor_worker_id_workers')),
    sa.ForeignKeyConstraint(['org_id'], ['organisations.id'], name=op.f('fk_referral_events_org_id_organisations')),
    sa.ForeignKeyConstraint(['referral_id'], ['referrals.id'], name=op.f('fk_referral_events_referral_id_referrals')),
    sa.PrimaryKeyConstraint('id', name=op.f('pk_referral_events')),
    sa.UniqueConstraint('referral_id', 'local_event_id', name='uq_referral_events_referral_local_event')
    )
    op.create_index('ix_referral_events_referral_time', 'referral_events', ['referral_id', 'occurred_at'], unique=False)


def downgrade() -> None:
    import os

    # Dropping every table is never a routine step. It only runs when someone says so on purpose.
    if os.environ.get("ALLOW_DESTRUCTIVE_DOWNGRADE") != "1":
        raise RuntimeError("Refusing to drop all tables. Set ALLOW_DESTRUCTIVE_DOWNGRADE=1 to confirm you want this.")
    op.drop_index('ix_referral_events_referral_time', table_name='referral_events')
    op.drop_table('referral_events')
    op.drop_index(op.f('ix_household_members_household_id'), table_name='household_members')
    op.drop_table('household_members')
    op.drop_index('ix_sync_operations_org_received', table_name='sync_operations')
    op.drop_table('sync_operations')
    op.drop_index('ix_sync_conflicts_entity', table_name='sync_conflicts')
    op.drop_table('sync_conflicts')
    op.drop_index('ix_referrals_recipient_status', table_name='referrals')
    op.drop_index('ix_referrals_creator', table_name='referrals')
    op.drop_table('referrals')
    op.drop_index('ix_households_org_updated', table_name='households')
    op.drop_table('households')
    op.drop_index('ix_household_updates_entity', table_name='household_updates')
    op.drop_table('household_updates')
    op.drop_index('ix_emergency_events_org_time', table_name='emergency_events')
    op.drop_table('emergency_events')
    op.drop_index(op.f('ix_devices_worker_id'), table_name='devices')
    op.drop_table('devices')
    op.drop_table('workers')
    op.drop_table('enrolment_codes')
    op.drop_index('ix_change_log_org_seq', table_name='change_log')
    op.drop_table('change_log')
    op.drop_table('organisations')
