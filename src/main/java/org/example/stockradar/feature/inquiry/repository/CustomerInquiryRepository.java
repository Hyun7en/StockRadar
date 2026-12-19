package org.example.stockradar.feature.inquiry.repository;

import org.example.stockradar.feature.inquiry.entity.CustomerInquiry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CustomerInquiryRepository extends JpaRepository<CustomerInquiry, Long> {

    List<CustomerInquiry> findByInquiryStatus(int inquiryStatus);

}
