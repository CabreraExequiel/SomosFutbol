package com.canchasya.api.repository;

import com.canchasya.api.model.PromocionCancha;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PromocionCanchaRepository extends JpaRepository<PromocionCancha, Long> {
    List<PromocionCancha> findByCanchaDuenoIdOrderByIdDesc(Long duenoId);
    List<PromocionCancha> findByCanchaIdAndActivaTrue(Long canchaId);
}
