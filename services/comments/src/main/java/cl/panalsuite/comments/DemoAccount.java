package cl.panalsuite.comments;

import java.util.List;

/** Mismas cuentas académicas que el servicio de solicitudes (el rol lo decide el servidor). */
record DemoAccount(long id, String name, String email, Role role) {
    enum Role { REQUESTER, OPERATOR, SUPERVISOR, MANAGEMENT, ADMIN }

    static final List<DemoAccount> ALL = List.of(
        account(1, "Sofía Rojas", "solicitante", Role.REQUESTER),
        account(2, "Tomás Vera", "solicitante2", Role.REQUESTER),
        account(3, "Diego Pérez", "resolutor", Role.OPERATOR),
        account(4, "Valentina Mora", "resolutor2", Role.OPERATOR),
        account(5, "Carla Soto", "supervisor", Role.SUPERVISOR),
        account(6, "Martín León", "gerencia", Role.MANAGEMENT),
        account(7, "Andrea Díaz", "admin", Role.ADMIN)
    );

    private static DemoAccount account(long id, String name, String login, Role role) {
        return new DemoAccount(id, name, login + "@panalbit.test", role);
    }

    /** Igual que Permissions.kt en Android: solicitante, resolutor y supervisor comentan. */
    boolean canComment() {
        return role == Role.REQUESTER || role == Role.OPERATOR || role == Role.SUPERVISOR;
    }
}
