package org.example

import io.gatling.javaapi.core.CoreDsl.*
import io.gatling.javaapi.core.Simulation
import io.gatling.javaapi.http.HttpDsl.*
import java.time.Duration

class PostsSimulation : Simulation() {

    private val httpProtocol = http
        .baseUrl(System.getProperty("baseUrl", "https://jsonplaceholder.typicode.com"))
        .acceptHeader("application/json")

    private val scn = scenario("GET_posts")
        .exec(
            http("GET_/posts")
                .get("/posts")
                .check(status().`is`(200))
                .check(jsonPath("$[0].id").exists())
        )

    init {
        setUp(
            scn.injectOpen(
                rampUsersPerSec(1.0).to(3.0).during(Duration.ofSeconds(5)),
                constantUsersPerSec(3.0).during(Duration.ofSeconds(10))
            )
        )
            .protocols(httpProtocol)
            .assertions(
                global().failedRequests().percent().lt(1.0),
                global().responseTime().percentile(95.0).lt(30_000)
            )
    }
}

