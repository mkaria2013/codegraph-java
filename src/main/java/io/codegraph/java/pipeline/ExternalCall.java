package io.codegraph.java.pipeline;

import com.github.javaparser.ast.expr.MethodCallExpr;

/**
 * A call from a project method to a method that is not declared in project source. CorePass records it; PersistencePass
 * and SpringPass read it (for example orderRepository.save(x), entityManager.persist(x), jdbcTemplate.query(sql)).
 *
 * @param callerId       node id of the enclosing project method or constructor
 * @param receiverType   fully qualified static type of the receiver when known (a project type such as pkg.OrderRepository,
 *                       or a library type such as javax.persistence.EntityManager); the source text of the type when not resolved; null when there is no receiver
 * @param receiverIsProjectType true when receiverType is a type declared in project source
 * @param method         method name
 * @param argCount       number of arguments
 * @param expr           the call expression (arguments are available for literal SQL or JPQL text)
 */
public record ExternalCall(String callerId, String receiverType, boolean receiverIsProjectType, String method, int argCount, MethodCallExpr expr) { }
