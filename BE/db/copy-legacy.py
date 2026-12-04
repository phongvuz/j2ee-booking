"""Copy the old public schema at V12 into the four empty service databases."""

import argparse
import os
import re
import shutil
import subprocess
import tempfile
from pathlib import Path


# Table order follows the foreign keys inside each database.
TABLES = {
    "auth": ("users", "user_identities", "auth_refresh_tokens", "auth_codes"),
    "trip": ("buses", "trips"),
    "employee": ("employees",),
    "booking": (
        "trip_snapshots", "orders", "order_seats", "trip_seat_holds",
        "vnpay_attempts", "payment_receipts", "ticket_emails", "ticket_cancellations",
    ),
}
SEQUENCE_TABLES = {"users", "user_identities", "buses", "trips", "employees", "orders", "order_seats",
                   "ticket_cancellations"}


def psql(service, statement, output=None):
    executable = Path(os.environ["PG_BIN"]) / "psql" if "PG_BIN" in os.environ else "psql"
    env = {**os.environ, "PGSERVICE": service, "PGCLIENTENCODING": "UTF8"}
    result = subprocess.run(
        [str(executable), "-X", "-w", "-Atq", "-v", "ON_ERROR_STOP=1", "-v", "VERBOSITY=terse", "-f", "-"],
        input=statement.encode("utf-8") if isinstance(statement, str) else None,
        stdin=None if isinstance(statement, str) else statement,
        stdout=output if output is not None else subprocess.PIPE,
        stderr=subprocess.PIPE,
        env=env,
    )
    if result.returncode:
        raise RuntimeError(f"psql failed for service '{service}'. Check the connection and schema.")
    return result.stdout.decode("utf-8").strip() if output is None else ""


def columns(service, table):
    output = psql(service, f"""
        SELECT column_name FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = '{table}' ORDER BY ordinal_position;
    """)
    names = output.splitlines()
    if not names or any(not re.fullmatch(r"[a-z][a-z0-9_]*", name) for name in names):
        raise RuntimeError(f"Missing or unsupported table {service}.{table}.")
    return names


def plan(services):
    version = psql("legacy", """
        SELECT EXISTS (SELECT 1 FROM public.flyway_schema_history WHERE version = '12' AND success);
    """)
    if version != "t":
        raise RuntimeError("Legacy database must be at Flyway V12.")
    result = {}
    for name, tables in TABLES.items():
        service = services[name]
        target = []
        for table in tables:
            source = "trips" if table == "trip_snapshots" else table
            fields = columns(service, table)
            if not set(fields).issubset(columns("legacy", source)):
                raise RuntimeError(f"Source columns do not match {name}.{table}.")
            if psql(service, f"SELECT EXISTS (SELECT 1 FROM public.{table});") != "f":
                raise RuntimeError(f"Destination {name}.{table} must be empty.")
            target.append((table, source, fields))
        result[name] = target
    return result


def copy_service(service, tables):
    # Temp file is closed on exit. Use text COPY to escape tabs, newlines and nulls.
    with tempfile.TemporaryFile() as transaction:
        def write(statement):
            transaction.write(statement.encode("utf-8"))

        write("BEGIN;\n")
        for target, source, fields in tables:
            write(f"LOCK TABLE public.{target} IN ACCESS EXCLUSIVE MODE;\n")
            write(f"""
                DO $$ BEGIN
                  IF EXISTS (SELECT 1 FROM public.{target}) THEN
                    RAISE EXCEPTION 'Destination table must be empty';
                  END IF;
                END $$;
            """)
            names = ", ".join(fields)
            write(f"COPY public.{target} ({names}) FROM STDIN;\n")
            with tempfile.TemporaryFile() as data:
                psql("legacy", f"COPY (SELECT {names} FROM public.{source}) TO STDOUT;", output=data)
                data.seek(0)
                shutil.copyfileobj(data, transaction)
            write("\\.\n")
            if target in SEQUENCE_TABLES:
                write(f"""
                    SELECT setval(sequence::regclass, COALESCE(last_id, 1), last_id IS NOT NULL)
                    FROM (SELECT pg_get_serial_sequence('public.{target}', 'id') AS sequence,
                                 max(id)::bigint AS last_id FROM public.{target}) ids
                    WHERE sequence IS NOT NULL;
                """)
        write("COMMIT;\n")
        transaction.seek(0)
        psql(service, transaction)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Copy after checking the source and empty targets.")
    args = parser.parse_args()
    services = {name: name + "_db" for name in TABLES}
    transfers = plan(services)
    print("Source V12 and four empty destinations verified.", flush=True)
    if args.apply:
        for name, tables in transfers.items():
            copy_service(services[name], tables)
            print(f"Copied {name}.", flush=True)


if __name__ == "__main__":
    try:
        main()
    except RuntimeError as failure:
        raise SystemExit(str(failure)) from failure
