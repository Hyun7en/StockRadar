package org.example.stockradar.feature.product.entity;

import jakarta.persistence.*;
import lombok.*;

@Getter
@Entity
@Table(name = "store")
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Store {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "store_id", nullable = false, unique = true)
    private Integer storeId;

    @Column(name = "store_name", length = 50, nullable = false, unique = true)
    private String name;
}
