package org.ruoyi.nail.creation.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.creation.domain.CreationReference;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.mapper.CreationReferenceMapper;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CreationPersistenceService {

    private final CreationTaskMapper taskMapper;
    private final CreationReferenceMapper referenceMapper;

    @Transactional(rollbackFor = Exception.class)
    public void insertTask(CreationTask task, List<CreationReference> references) {
        taskMapper.insert(task);
        for (CreationReference reference : references) {
            reference.setTaskId(task.getId());
            referenceMapper.insert(reference);
        }
    }
}
