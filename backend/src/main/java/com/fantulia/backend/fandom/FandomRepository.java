package com.fantulia.backend.fandom;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

// Extending JpaRepository is enough: Spring Data writes the implementation at
// start-up, and derives the query of findBySlug from the method name.
public interface FandomRepository extends JpaRepository<Fandom, Long> {

	Optional<Fandom> findBySlug(String slug);

}
