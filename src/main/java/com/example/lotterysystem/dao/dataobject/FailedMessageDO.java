package com.example.lotterysystem.dao.dataobject;

import lombok.Data;

import java.util.Date;

@Data
public class FailedMessageDO {

    private Long id;

    private String messageId;

    private String messageData;

    private String status;

    private Integer retryCount;

    private String lastError;

    private Date createdTime;

    private Date updatedTime;
}