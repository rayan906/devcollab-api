package com.devcollab.devcollab.repository;

import com.devcollab.devcollab.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TaskRepository extends JpaRepository<Task, String>, JpaSpecificationExecutor<Task> {

    List<Task> findAllByParentTaskId(String parentTaskId);

    List<Task> findAllByParentTaskIdIn(List<String> parentTaskIds);
}
