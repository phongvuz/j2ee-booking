package TripService;

import org.springframework.jdbc.core.simple.JdbcClient;

final class TestDriver {
    static long id(JdbcClient db) {
        return db.sql("""
                INSERT INTO employees(emp_code, name, role, phone) VALUES ('TEST-DRIVER','Test Driver','Driver','0900111111')
                ON CONFLICT(emp_code) DO UPDATE SET role = 'Driver' RETURNING id
                """).query(Long.class).single();
    }
}
