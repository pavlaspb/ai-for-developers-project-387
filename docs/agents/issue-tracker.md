# Трекер задач

Карту решений, спецификации и задачи храним в [GitHub Issues календаря](https://github.com/pavlaspb/ai-for-developers-project-387/issues). Для публикации спецификации создай issue. Чтобы получить задачу, прочитай её описание, метки и комментарии.

## Решения первого проекта

[Исходная спецификация](https://github.com/pavlaspb/ai-for-developers-project-386/issues/10) и [карта решений](https://github.com/pavlaspb/ai-for-developers-project-386/issues/1) остались в репозитории первого проекта. Ссылайся на них полными ссылками. Короткие номера задач относятся к текущему репозиторию.

## Работа с GitHub CLI

Выполняй команды из корня проекта. При локальной работе перед первой записью проверь через `gh repo view --json nameWithOwner,viewerPermission`, что выбран `pavlaspb/ai-for-developers-project-387` и хватает прав. Для записи используй учётную запись `pavlaspb` в рамках команды, сохраняя активный аккаунт для других проектов.

В GitHub Actions используй настроенный `GH_TOKEN` для задач и комментариев. Воркфлоу сам публикует итоговое сообщение OpenCode, запускает проверки, отправляет изменения и создаёт черновик PR. Не дублируй эти действия. Не выводи значения токенов.

- Получить задачу — `gh issue view <номер> --json number,title,body,labels,comments`.
- Найти открытые задачи — `gh issue list --state open`. Для фильтра по метке добавь `--label <метка>`.
- Создать задачу — `gh issue create --title "Заголовок" --body-file <файл>`.
- Сменить статус — `gh issue edit <номер> --remove-label <прежняя> --add-label <новая>`. См. [метки](triage-labels.md).
- Перед закрытием запиши результат через `gh issue comment <номер> --body-file <файл>`, затем выполни `gh issue close <номер>`.

**PRs as a request surface: no.** Внешние pull requests в очередь разбора задач не входят.

## Связи задач

Разделяй вложенность и порядок выполнения. Дочерние задачи входят в спецификацию. Зависимость означает, что одну задачу можно начать только после закрытия другой.

- Свяжи дочернюю задачу с родительской через `gh api --method POST repos/{owner}/{repo}/issues/<parent>/sub_issues -F sub_issue_id=<child-id>`.
- Укажи блокирующую задачу через `gh api --method POST repos/{owner}/{repo}/issues/<child>/dependencies/blocked_by -F issue_id=<blocker-id>`.
- В пути используй номер задачи. Для полей `sub_issue_id` и `issue_id` получи числовой идентификатор через `gh api repos/{owner}/{repo}/issues/<номер> --jq .id`.
- Число открытых зависимостей проверь через `gh api repos/{owner}/{repo}/issues/<номер> --jq .issue_dependencies_summary.blocked_by`. Дождись закрытия всех блокирующих задач.

Если GitHub не поддерживает эти связи, добавь в начало описания дочерней задачи строку `Part of #<parent>` и при наличии зависимостей строку `Blocked by: #<номер>, #<номер>`. В родительской задаче веди список дочерних задач.

## Карта решений wayfinder

Карта — одна задача с меткой `wayfinder:map`. Отдельные вопросы оформи как дочерние задачи с метками `wayfinder:research`, `wayfinder:prototype`, `wayfinder:grilling` или `wayfinder:task`.

Получи список через `gh api --paginate repos/{owner}/{repo}/issues/<map>/sub_issues` или прочитай его в карте. Выбери первую по порядку открытую задачу без исполнителя и открытых зависимостей. При начале работы назначь её на себя через `gh issue edit <номер> --add-assignee @me`. После решения оставь ответ в комментарии, закрой задачу и добавь краткий вывод со ссылкой в раздел `Decisions so far` карты.
